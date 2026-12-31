"""HTTP client for RevenueHttpIT. Leave billing amounts and states to the application."""
from collections import Counter
from datetime import date, timedelta
import json
import os
from pathlib import Path
import re
import sys
from urllib.request import Request, build_opener, ProxyHandler
from urllib.error import HTTPError

from run_test import HERE, sql

OUT = Path(os.environ["HH_OUT"])
BASE = "http://127.0.0.1:%d/hotelhub/api" % int(sys.argv[1])
HTTP = build_opener(ProxyHandler({}))
TOKENS = {}
CALLS = Counter()
TODAY = date.fromisoformat(sql("select (now() at time zone 'Asia/Ho_Chi_Minh')::date;"))


def day(offset):
    return (TODAY + timedelta(days=offset)).isoformat()


def request(path, actor=None, body=None, method=None):
    headers = {"Content-Type": "application/json"}
    if actor:
        if actor not in TOKENS:
            auth = request("/auth/login", body={"username": actor, "password": os.environ["HH_PASS"]})
            TOKENS[actor] = auth["accessToken"]
        headers["Authorization"] = "Bearer " + TOKENS[actor]
    data = json.dumps(body).encode() if body is not None else None
    req = Request(BASE + path, data, headers, method=method)
    try:
        with HTTP.open(req, timeout=30) as resp:
            result = json.load(resp)
    except HTTPError as exc:
        raise RuntimeError((actor, path, exc.code, exc.read().decode()[:800])) from None
    if not result["success"]:
        raise RuntimeError((actor, path, result["message"]))
    CALLS[re.sub(r"[\da-f-]{36}", "{id}", path.split("?")[0])] += 1
    return result.get("data")


def check(value, expected, context):
    if value != expected:
        raise ValueError((context, value, expected))


def plan(i):
    # planned arrival, duration, booking date, final state
    if i < 100:
        start = -59 + i * 55 // 100
        return start, 1 + (i * 7 % 5), max(-59, start - i % 4), "CHECKED_OUT"
    if i < 112:
        cancel = -2 - (i - 100) * 3
        return cancel + 3, 2, cancel - 1, "CANCELLED"
    if i < 118:
        start = -4 - (i - 112) * 5
        return start, 1, start - 1, "NO_SHOW"
    if i < 133:
        start = -(i % 3)
        return start, 4, start - 1, "CHECKED_IN"
    return 5 + (i - 133) // 4, 2, 0 if i >= 145 else -(i % 6), ("PENDING" if i >= 145 else "CONFIRMED")


def simulate(i, rooms):
    start, nights, created, state = plan(i)
    user = i % 100 + 1
    name = "rev%03d" % user
    desk = "rev_desk"
    closed = state == "CHECKED_OUT"
    active = state == "CHECKED_IN"
    cancelled = state == "CANCELLED"
    pending = state == "PENDING"
    selected = [rooms[i % len(rooms)]]
    if closed and i % 13 == 0:
        selected.append(rooms[(i + 16) % len(rooms)])
    rate = sum(r["rate"] for r in selected)
    price = rate * nights
    full = i % 3 == 0
    advance = 0 if pending else price if full else price * 3 // 10
    api_start = 0 if closed or active else 3 if cancelled else max(1, start)
    dates = dict(checkInDate=day(api_start), checkOutDate=day(api_start + nights))
    availability = request("/v1/bookings/availability?checkInDate={checkInDate}&checkOutDate={checkOutDate}".format(**dates), name)
    available = {r["roomTypeId"] for r in availability if r["availableRoomsCount"] > 0}
    if any(r["type"] not in available for r in selected):
        raise ValueError(("Sold out", i))
    created_booking = request("/v1/bookings/my", name, dict(
        dates, expectedCheckInTime="23:30", fullName="Khách thử %d" % user,
        phoneNumber="0988000%03d" % user, email=name + "@example.test",
        idType="PASSPORT", idNumber="TEST" + name,
        paymentMethod="VN_PAY" if pending else "WALLET", payFullAmount=full,
        items=[dict(roomTypeId=r["type"], roomId=r["id"], adults=1, children=0, quantity=1)
               for r in selected]))
    code, uid = created_booking["bookingCode"], created_booking["bookingId"]
    if not re.fullmatch(r"[a-f0-9-]{36}", uid):
        raise ValueError(uid)
    check(created_booking["totalAmount"], price, code)
    check(created_booking["status"], "PENDING" if pending else "CONFIRMED", code)
    url = "/v1/bookings/" + uid
    last = created_booking
    extra = settlement = 0
    tasks = []
    if closed or active:
        assignments = [dict(bookingItemId=x["bookingItemId"], roomId=x["roomId"]) for x in last["items"]]
        last = request(url + "/check-in", desk, {"roomAssignments": assignments})
        check(last["status"], "CHECKED_IN", code)
        if i % 4 != 0:
            kind, amount = [("LAUNDRY", 45000), ("DAMAGE_FEE", 120000), ("OTHER", 75000),
                            ("MINIBAR", 25000), ("EXTRA_GUEST", 100000)][i % 5]
            quantity = 1 + i % 2
            request("/v1/billing/charges", desk, dict(bookingCode=code, chargeType=kind,
                    description="Kiểm thử " + kind, unitPrice=amount, quantity=quantity))
            extra = amount * quantity
        if closed:
            settlement = price + extra - advance
            payload = {"minibarByRoom": {r["id"]: {} for r in selected}}
            if settlement:
                payload["settlement"] = dict(method="CASH", amount=settlement)
            last = request(url + "/check-out", desk, payload)
            jobs = request("/v1/housekeeping/tasks?status=PENDING", "rev_hk")
            check(sorted(t["roomId"] for t in jobs), sorted(r["id"] for r in selected), code)
            for task in jobs:
                tasks.append(task["taskId"])
                path = "/v1/housekeeping/tasks/" + task["taskId"]
                request(path + "/start", "rev_hk", {}, "PATCH")
                request(path + "/complete", "rev_hk", {}, "PATCH")
    elif cancelled:
        last = request(url + "/cancel", desk, dict(reason="Đổi lịch thử nghiệm", expectedRefund=advance))
    elif state == "NO_SHOW":
        # Make the grace period expire before using the normal staff endpoint.
        sql(f"UPDATE bookings SET check_in_date=current_date-2, check_out_date=current_date-1 WHERE id='{uid}';")
        last = request(url + "/no-show", desk, {})
    check(last["status"], state, code)
    # One late arrival and one early departure, keeping the original invoice.
    arrival = start + int(i == 22)
    end = start + nights - int(i == 44)
    return dict(id=uid, code=code, username=name, state=state, created=created, start=start,
                finish=start+nights, arrival=arrival, departure=end, service_day=end if closed else 0,
                advance=advance, refund=advance if cancelled else 0, settlement=settlement,
                extra=extra, rooms=selected, tasks=tasks)


def main():
    sql((HERE / "seed.sql").read_text("utf8"))
    rooms = json.loads(sql("""
        SELECT json_agg(json_build_object('id',r.id,'number',room_number,'type',t.id,
          'code',t.code,'rate',t.base_price::int) ORDER BY rownum, t.code)
        FROM (SELECT *,row_number() over(partition by room_type_id order by room_number) rownum FROM rooms) r
        JOIN room_types t ON t.id=r.room_type_id;
    """))
    check(len(rooms), 42, "inventory")
    rows = []
    for i in range(150):
        rows.append(simulate(i, rooms))
        if i % 10 == 0 or i == 149:
            print(i + 1, rows[-1]["code"], rows[-1]["state"])
    (OUT / "scenario.json").write_text(json.dumps(rows, indent=2), "utf8")
    from verify import verify
    verify(rows, TODAY, OUT, request, CALLS)


if __name__ == "__main__":
    main()
