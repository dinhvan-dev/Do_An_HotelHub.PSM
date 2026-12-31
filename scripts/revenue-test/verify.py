"""Independent oracle. No report response or persisted amount feeds the expected totals."""
from collections import Counter, defaultdict
import csv
from datetime import date, timedelta
from decimal import Decimal, ROUND_HALF_UP
import json
import math
import os

from run_test import HERE, sql


def rounded(n, d, places="1"):
    return float((Decimal(n) / Decimal(d)).quantize(Decimal(places), rounding=ROUND_HALF_UP)) if d else 0


def oracle(rows, today):
    ledger = {}
    types = defaultdict(Counter)
    for offset in range(-119, 1):
        ledger[offset] = dict(date=(today + timedelta(days=offset)).isoformat(), revenue=0, roomRevenue=0,
                              serviceRevenue=0, roomsSold=0, availableRooms=42, netPayments=0)
    for row in rows:
        booked = row["created"]
        ledger[booked]["netPayments"] += row["advance"]
        if row["refund"]:
            ledger[booked + 1]["netPayments"] -= row["refund"]
        if row["settlement"]:
            ledger[row["departure"]]["netPayments"] += row["settlement"]
        if row["state"] not in ("CHECKED_IN", "CHECKED_OUT"):
            continue
        ledger[row["service_day"]]["serviceRevenue"] += row["extra"]
        for d in range(row["arrival"], min(1, row["departure"])):
            for room in row["rooms"]:
                ledger[d]["roomsSold"] += 1
                ledger[d]["roomRevenue"] += room["rate"]
                types[d, room["code"]]["totalRevenue"] += room["rate"]
                types[d, room["code"]]["totalNightsSold"] += 1
    for entry in ledger.values():
        entry["revenue"] = entry["roomRevenue"] + entry["serviceRevenue"]
        entry["occupancyRate"] = 100 * entry["roomsSold"] / 42

    def period(days):
        now = range(1-days, 1)
        prev = range(1-2*days, 1-days)
        def total(key, dates=now):
            return sum(ledger[d][key] for d in dates)
        room = total("roomRevenue")
        sold = total("roomsSold")
        rev = total("revenue")
        capacity = 42 * days
        prior = total("revenue", prev)
        prior_nights = total("roomsSold", prev)
        metrics = dict(totalRevenue=rev, roomRevenue=room, serviceRevenue=total("serviceRevenue"),
                       totalNightsSold=sold, availableRoomNights=capacity, netPayments=total("netPayments"),
                       occupancyRate=100*sold/capacity, adr=rounded(room, sold), revPar=rounded(room, capacity),
                       totalBookings=sum(r["created"] in now for r in rows),
                       cancelledBookings=sum(r["state"] == "CANCELLED" and r["created"]+1 in now for r in rows),
                       revenueGrowth=rounded(100*(rev-prior), prior, "0.01") if prior else None,
                       occupancyGrowth=rounded(100*(sold-prior_nights), capacity, "0.01") if prior_nights else None)
        by_type = defaultdict(Counter)
        for (d, code), values in types.items():
            if d in now:
                by_type[code].update(values)
        for values in by_type.values():
            values["occupancyRate"] = rounded(100*values["totalRevenue"], room, "0.01")
        return metrics, [ledger[d] for d in now], by_type

    return period


def verify(rows, today, out, request, calls):
    expected = oracle(rows, today)
    sql((HERE / "timeline.sql").read_text("utf8").replace("__PLAN__", json.dumps(rows)))
    if sql("select (now() at time zone 'Asia/Ho_Chi_Minh')::date;") != str(today):
        raise RuntimeError("Date changed during test")
    report = dict(database=os.environ["HH_TEST_DB"], today=str(today), states=Counter(r["state"] for r in rows),
                  errors=[], checks=0, periods={})

    def compare(path, want, got):
        report["checks"] += 1
        if want == got or (isinstance(want, float) and isinstance(got, (int, float))
                           and math.isclose(want, got, rel_tol=0, abs_tol=1e-8)):
            return
        report["errors"].append(dict(field=path, expected=want, actual=got))

    def fields(path, want, got):
        for key, val in want.items():
            compare(path + "." + key, val, got.get(key))

    for days in [1, 7, 30, 60]:
        def fetch(endpoint):
            return request("/v1/reports/%s?days=%s" % (endpoint, days), "rev_acc")
        want, daily, by_type = expected(days)
        actual = fetch("revenue")
        prefix = str(days) + "d"
        fields(prefix, want, actual)
        for key, series in [("daily", actual["daily"]), ("occupancy", fetch("occupancy"))]:
            compare(prefix + "." + key + ".length", days, len(series))
            for ref, entry in zip(daily, series):
                fields(prefix + "." + key + "." + ref["date"], ref, entry)
        for key, types in [("roomTypes", actual["roomTypes"]), ("byType", fetch("revenue-by-room-type"))]:
            compare(prefix + "." + key, sorted(by_type), sorted(t["roomTypeCode"] for t in types))
            for item in types:
                code = item["roomTypeCode"]
                fields(prefix + "." + key + "." + code, by_type.get(code, {}), item)
        report["periods"][days] = dict(expected=want, actual=actual, daily=daily, types=by_type)
        print(days, want, "errors:", len(report["errors"]))
    report["calls"] = calls
    (out / "report.json").write_text(json.dumps(report, indent=2, ensure_ascii=False), "utf8")
    audit_saved(out)
    if report["errors"]:
        raise AssertionError(report["errors"][:5])


def audit_saved(out):
    report = json.loads((out / "report.json").read_text("utf8"))
    rows = json.loads((out / "scenario.json").read_text("utf8"))
    if report["database"] != os.environ["HH_TEST_DB"]:
        raise ValueError("Report database mismatch")
    today = date.fromisoformat(report["today"])
    query = (HERE / "audit.sql").read_text("utf8").replace("current_date", f"DATE '{today}'")
    db = json.loads(sql(query))
    totals = oracle(rows, today)(60)[0]
    wanted = dict(guests=100, completedGuests=100, bookings=150, rooms=42, days=60,
                  nights=totals["totalNightsSold"], roomRevenue=totals["roomRevenue"],
                  extras=totals["serviceRevenue"], netPayments=totals["netPayments"],
                  payments=sum(r[k] > 0 for r in rows for k in ["advance", "refund", "settlement"]),
                  refunds=12, cleanings=sum(len(r["rooms"]) for r in rows if r["state"]=="CHECKED_OUT"),
                  overlaps=0, unsettled=0, walletErrors=0)
    errors = [key for key in wanted if wanted[key] != db[key]]
    audit = dict(actual=db, expected=wanted, errors=errors)
    (out / "audit.json").write_text(json.dumps(audit, indent=2), "utf8")
    print("PostgreSQL:", db)
    export(report, rows, out, audit)
    if errors or report["errors"]:
        raise AssertionError((errors, report["errors"][:5]))


def export(report, rows, out, audit):
    from summary import render
    with (out / "daily.csv").open("w", encoding="utf-8-sig", newline="") as file:
        daily = report["periods"]["60"]["actual"]["daily"]
        writer = csv.DictWriter(file, list(daily[0]))
        writer.writeheader()
        writer.writerows(daily)
    extracts = {
        "bookings": """SELECT u.username,b.booking_code,b.status,b.created_at::date AS booked,
            check_in_date,actual_check_in_date,check_out_date,actual_check_out_date,
            total_amount,deposit_amount FROM bookings b JOIN guests g ON b.guest_id=g.id
            JOIN users u ON g.user_id=u.id ORDER BY booked,b.booking_code""",
        "payments": """SELECT b.booking_code,p.created_at::date AS paid_on,p.payment_method,
            p.payment_type,p.payment_status,p.amount FROM payments p JOIN bookings b ON b.id=p.booking_id
            ORDER BY p.created_at,b.booking_code""",
        "users": """SELECT u.username, g.full_name, g.total_stays, w.balance
            FROM guests g JOIN users u ON g.user_id=u.id JOIN guest_wallets w ON w.guest_id=g.id
            ORDER BY u.username"""
    }
    for name, query in extracts.items():
        data = sql(f"""BEGIN READ ONLY; SET LOCAL TIME ZONE 'Asia/Ho_Chi_Minh';
                   COPY ({query}) TO STDOUT WITH CSV HEADER; COMMIT;""")
        (out / (name + ".csv")).write_text(data + "\n", "utf-8-sig")
    (out / "index.html").write_text(render(report, rows, audit), "utf8")
