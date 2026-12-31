"""Portable HTML evidence from the recorded HTTP run and SQL audit."""
from collections import Counter
from html import escape
import math


LABELS = {
    "totalRevenue": "Tổng doanh thu", "roomRevenue": "Doanh thu phòng",
    "serviceRevenue": "Dịch vụ và phụ thu", "occupancyRate": "Tỷ lệ lấp đầy",
    "adr": "Giá phòng trung bình (ADR)", "revPar": "Doanh thu phòng sẵn có (RevPAR)",
    "totalNightsSold": "Đêm phòng đã bán", "availableRoomNights": "Đêm phòng khả dụng",
    "netPayments": "Dòng tiền thuần", "revenueGrowth": "Tăng trưởng doanh thu",
    "occupancyGrowth": "Thay đổi tỷ lệ lấp đầy", "totalBookings": "Đơn tạo trong kỳ",
    "cancelledBookings": "Đơn hủy trong kỳ",
}


def number(x):
    return f"{x:,.0f}".replace(",", ".")


def fmt(key, x):
    if x is None:
        return "—"
    if key in ("occupancyRate", "revenueGrowth", "occupancyGrowth"):
        return f"{x:.2f}".replace(".", ",") + (" điểm %" if key == "occupancyGrowth" else "%")
    return number(x)


def vn_date(d):
    return "/".join(reversed(d.split("-")))


def render(report, rows, audit):
    db = audit["actual"]
    failures = len(report["errors"]) + len(audit["errors"])
    status = f"{failures} sai lệch" if failures else "Đạt · Không có sai lệch"
    css = """
    *{box-sizing:border-box}body{margin:auto;max-width:1100px;padding:32px 18px 70px;background:#f4f6f6;color:#142f3d;font:15px/1.55 system-ui}
    header,section{background:white;border-radius:16px;padding:24px;margin-bottom:18px;border:1px solid #dde5e5}
    header{background:#123344;color:white}header p{color:#d4e6ec}h1{font-size:clamp(24px,4vw,36px);margin:8px 0}
    h2{font-size:21px;margin:0 0 8px}p{margin:6px 0;color:#465e6a}b{color:#087360}header b{color:#a7eed5}
    .bad{color:#b32a27}.scroll{overflow:auto}table{border-collapse:collapse;width:100%;white-space:nowrap;font-variant-numeric:tabular-nums}
    td,th{padding:9px;text-align:right;border-bottom:1px solid #e1e8ec}td:first-child,th:first-child{text-align:left}
    th{font-size:13px;background:#edf4f6;color:#385865}tbody tr:first-child{font-weight:700}tr:hover{background:#f2fafa}
    a{color:#115d69;margin-right:12px}details{margin-top:18px}summary{cursor:pointer;color:#126472;font-weight:600}
    input{position:absolute;opacity:0}label{display:inline-block;padding:8px 14px;border-radius:8px;margin:0 5px 14px 0;cursor:pointer}
    input:checked+label{background:#087360;color:white}input:focus-visible+label{outline:2px solid orange}
    .period{display:none}#p1:checked~.s1,#p7:checked~.s7,#p30:checked~.s30,#p60:checked~.s60{display:block}
    @media(max-width:600px){header,section{padding:14px}label{padding:6px;font-size:14px}}
    @media print{.period{display:block;break-before:page}label,input,details{display:none}section{break-inside:avoid}}
    """
    html = [f"""<!doctype html><html lang="vi"><meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1"><title>HotelHub · Đối chiếu doanh thu</title>
    <style>{css}</style><header><b>HOTELHUB &nbsp; / &nbsp; KIỂM THỬ DOANH THU</b>
    <h1>{status}</h1><p>{number(report['checks'])} phép đối chiếu API · {len(db)} kiểm tra PostgreSQL · {vn_date(report['today'])}</p>
    <p>{db['guests']} khách · {db['bookings']} đơn · {db['rooms']} phòng · {db['days']} ngày lưu trú</p></header>"""]
    for n in report["periods"]:
        name = "Hôm nay" if n == "1" else n + " ngày"
        selected = "checked" if n == "30" else ""
        html.append(f'<input type="radio" name="period" id="p{n}" {selected}><label for="p{n}">{name}</label>')
    for n, data in report["periods"].items():
        actual = data["actual"]
        days = actual["daily"]
        html.append(f"""<section class="period s{n}"><h2>{vn_date(days[0]['date'])} – {vn_date(days[-1]['date'])}</h2>
        <p>Đơn vị tiền tệ là đồng. Dấu gạch ngang biểu thị kỳ trước không có mẫu số để tính tăng trưởng.</p>
        <div class="scroll"><table><thead><tr><th>Chỉ số</th><th>Tính độc lập</th><th>API trả về</th><th>Kết quả</th></tr></thead><tbody>""")
        for key, title in LABELS.items():
            want, got = data["expected"][key], actual.get(key)
            ok = want == got or (want is not None and got is not None and math.isclose(want, got, abs_tol=1e-8, rel_tol=0))
            mark = "<b>Khớp</b>" if ok else '<b class="bad">Lệch</b>'
            html.append(f"<tr><td>{title}</td><td>{fmt(key,want)}</td><td>{fmt(key,got)}</td><td>{mark}</td></tr>")
        html.append("""</tbody></table></div><details><summary>Doanh thu phòng theo hạng</summary>
        <div class="scroll"><table><tr><th>Hạng</th><th>Đêm bán</th><th>Doanh thu phòng</th><th>Tỷ trọng</th></tr>""")
        for t in actual["roomTypes"]:
            html.append(f"""<tr><td>{escape(t['roomTypeName'])}</td><td>{t['totalNightsSold']}</td>
                <td>{number(t['totalRevenue'])}</td><td>{fmt('occupancyRate',t['occupancyRate'])}</td></tr>""")
        html.append("""</table></div></details><details><summary>Chi tiết từng ngày</summary><div class="scroll">
        <table><tr><th>Ngày</th><th>Đêm bán</th><th>Phòng</th><th>Dịch vụ</th><th>Tổng</th><th>Dòng tiền thuần</th></tr>""")
        for d in reversed(days):
            html.append("<tr><td>" + vn_date(d["date"]) + "</td>" + "".join(
                f"<td>{number(d[k])}</td>" for k in ("roomsSold","roomRevenue","serviceRevenue","revenue","netPayments")) + "</tr>")
        html.append("</table></div></details></section>")

    diff = Counter()
    for row in rows:
        state = row["state"]
        diff[state] += row["advance"] + row["settlement"] - row["refund"]
        if state in ("CHECKED_IN", "CHECKED_OUT"):
            nights = min(row["departure"], 1) - row["arrival"]
            diff[state] -= sum(r["rate"] for r in row["rooms"]) * nights + row["extra"]
    html.append("""<section><h2>Vì sao dòng tiền khác doanh thu trong 60 ngày?</h2>
    <p>Dòng tiền theo ngày thanh toán và hoàn tiền. Doanh thu theo đêm lưu trú cùng ngày ghi nhận từng khoản phí.</p>
    <div class="scroll"><table><tr><th>Trạng thái đơn</th><th>Số đơn</th><th>Dòng tiền trừ doanh thu (₫)</th></tr>""")
    for s, name in [("CONFIRMED","Đã xác nhận, chưa nhận phòng"),("CHECKED_IN","Đang lưu trú"),
                    ("NO_SHOW","Không đến"),("CHECKED_OUT","Đã trả phòng"),("CANCELLED","Đã hủy"),("PENDING","Chờ thanh toán")]:
        html.append(f"<tr><td>{name}</td><td>{report['states'][s]}</td><td>{number(diff[s])}</td></tr>")
    html.append(f"""<tr><td><b>Tổng chênh lệch theo kịch bản</b></td><td>{db['bookings']}</td><td><b>{number(sum(diff.values()))}</b></td></tr></table></div>
    <p>Hai đơn mô phỏng nhận muộn hoặc trả sớm một ngày. SQL giữ nguyên hóa đơn đã thanh toán khi điều chỉnh ngày thực tế. Tổng tiền phòng đã thu ngoài số đêm ghi nhận của hai đơn là {number(diff['CHECKED_OUT'])} ₫.</p></section>
    <section><h2>Kiểm tra dữ liệu gốc</h2><p>{db['payments']} giao dịch, gồm {db['refunds']} khoản hoàn tiền. Đã dọn phòng {db['cleanings']} lượt.</p>
    <p>{db['overlaps']} đêm trùng phòng · {db['unsettled']} hóa đơn trả phòng lệch tiền · {db['walletErrors']} ví lệch số dư.</p>
    <p>API chạy tuần tự trên PostgreSQL riêng. Redis và Kafka được giả lập. Thanh toán dùng ví thử và tiền mặt mô phỏng. Đơn chờ VNPay dừng trước bước gọi cổng.</p>
    <p>Mốc ngày theo giờ Việt Nam. Kỳ 60 ngày chỉ được gọi qua API. Cơ sở dữ liệu <code>{escape(report['database'])}</code>.</p>
    <p><a href="daily.csv">Theo ngày</a><a href="users.csv">Khách</a><a href="bookings.csv">Đặt phòng</a><a href="payments.csv">Giao dịch</a>
    <a href="report.json">Kết quả API</a><a href="audit.json">Kiểm tra SQL</a></p></section></html>""")
    return "\n".join(html)
