# Kiểm thử báo cáo doanh thu HotelHub

Bộ kiểm thử dùng JDK 21, Maven Wrapper, Python 3.8 trở lên và psql PostgreSQL 18.
Tài khoản PostgreSQL cục bộ trong `HotelHub/.env` cần quyền tạo database khi chạy mới.
Python chỉ dùng thư viện chuẩn. Kết quả được lưu trong `results/<tên database>/` và không đưa vào Git.

## Chạy bằng PowerShell từ thư mục scripts/revenue-test

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21.0.10'
python run_test.py
```

Có thể đặt `HH_MVN` bằng đường dẫn đầy đủ tới mvn.cmd. Đặt `HH_M2` bằng đường dẫn tới kho thư viện Maven đã tải đủ để chạy offline.

Lệnh tạo database riêng theo mẫu `hh_revenue_<12 ký tự hex>`. Database của ứng dụng đang dùng không bị thay đổi.
Spring Boot dùng cổng ngẫu nhiên trên 127.0.0.1 và tắt sau kiểm thử. Nếu chạy lỗi trước khi có báo cáo, script dọn database vừa tạo và giữ log.
Nếu đã xuất kết quả thì database được giữ lại để kiểm tra. Mỗi lần chạy mới sẽ có một database riêng.

## Xem kết quả

Mở `index.html` trong thư mục kết quả. Chọn 1, 7, 30 hoặc 60 ngày và mở các bảng theo ngày hoặc hạng phòng.
Có thể kiểm tra lại 16 chỉ tiêu SQL với kịch bản đã lưu theo ngày chốt ban đầu và xuất lại HTML, CSV bằng lệnh sau.

```powershell
python run_test.py --verify hh_revenue_d126e8c965b1
```

Thay tên database bằng mã lần chạy cần kiểm tra. Lệnh này đọc PostgreSQL, dùng lại kết quả API đã lưu và không tạo booking. Để kiểm tra bản backend mới, chạy lại lệnh không có tham số.

- `users.csv`, `bookings.csv`, `payments.csv` trích từ PostgreSQL. Mật khẩu thử được sinh ngẫu nhiên cho từng lần chạy và không ghi vào các tệp này.
- `daily.csv` là chuỗi 60 ngày của API. `scenario.json` ghi kế hoạch đầu vào, ngày là số ngày lệch so với ngày chốt.
- `report.json` ghi kết quả kỳ vọng, dữ liệu API tổng quan, số phép so sánh và mọi sai lệch. `audit.json` ghi đối chiếu SQL.
- `backend.log` và `workflow.log` ghi kết quả của Maven và chương trình gọi HTTP.

## Xem trên giao diện React

Chạy từ thư mục này với JDK 21, Node.js và thư viện đã cài trong dự án `hotelhub-frontend`.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21.0.10'
python preview.py hh_revenue_d126e8c965b1
```

Nhập mật khẩu mới cho riêng tài khoản kế toán thử `rev_acc` khi được hỏi. Mở [Báo cáo](http://127.0.0.1:5174/dashboard/reports)
khi `spring-preview.log` hiện dòng `Revenue preview ready`. Giao diện 5174 chuyển tiếp yêu cầu đến Spring Boot 8082.
Phiên này dùng dữ liệu PostgreSQL đã có, tắt tự hủy đặt phòng, giả lập Redis và Kafka, chỉ dành cho xem báo cáo.
Các bộ lọc tính theo ngày hiện tại trên máy, nên khi mở vào ngày khác số liệu có thể thay đổi.
Kết quả tại ngày chạy thử vẫn có trong `index.html`.

Để dừng riêng bản xem thử, đổi tên tệp `preview.running` trong thư mục kết quả của lần chạy đó, ví dụ bằng PowerShell từ thư mục này.

```powershell
Rename-Item -LiteralPath .\results\hh_revenue_d126e8c965b1\preview.running -NewName ('preview-stopped-' + [guid]::NewGuid())
```

## Dùng phiên admin hiện tại trên localhost:5173

Mở [Báo cáo](http://localhost:5173/dashboard/reports) hoặc [Hồ sơ khách](http://localhost:5173/dashboard/guests).
Chế độ này dành cho tài khoản `admin` đang hoạt động trong database `hotelhub` trên máy.
Backend chính 8081 tiếp tục đăng nhập, làm mới phiên và trả thông tin cá nhân. Backend 8083 xác thực
JWT bằng cấu hình hiện tại, đọc quyền admin từ database chính và đọc dữ liệu nghiệp vụ từ database thử.
Không sao chép mật khẩu. Backend 8083 chỉ phục vụ các yêu cầu GET và kết nối database thử ở chế độ chỉ đọc.

Để trở về dữ liệu gốc, đổi `HH_ADMIN_PREVIEW=1` thành `HH_ADMIN_PREVIEW=0` trong
`hotelhub-frontend/.env.development.local`, rồi tải lại trang. Có thể dừng riêng backend 8083
bằng cách đổi tên tệp `admin-preview.running` trong thư mục kết quả lần chạy.

Sau khi khởi động lại máy, nếu cần xem tiếp dữ liệu thử, chạy backend 8081 và frontend 5173 như bình thường.
Nếu phiên trước kết thúc đột ngột, kiểm tra cổng 8083 đã trống trước khi đổi tên tệp trạng thái còn sót.
Từ thư mục `scripts/revenue-test`, chạy với JDK 21 và giữ cửa sổ này mở.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21.0.10'
python admin_preview.py hh_revenue_d126e8c965b1
```

Khi `admin-preview.log` có dòng `Admin preview ready`, đặt lại `HH_ADMIN_PREVIEW=1` rồi tải lại 5173.
Cổng 5174 có thể tiếp tục dùng độc lập với tài khoản kế toán thử.

## Phạm vi

1. SQL tạo 100 tài khoản khách, 3 nhân viên và ví thử. Mở rộng 16 phòng mẫu thành 42 phòng. Không sao chép dữ liệu khách thật.
2. Mỗi khách đăng nhập, xem phòng trống, đặt phòng và thanh toán bằng ví. Lễ tân nhận phòng, thêm dịch vụ, quyết toán khi trả phòng. Nhân viên buồng phòng bắt đầu và hoàn tất việc dọn phòng. Có 100 đơn trả phòng và 50 đơn bổ sung ở 5 trạng thái.
3. SQL phân bổ lại ngày theo giờ Việt Nam. Các mã đơn vẫn mang ngày tạo ban đầu qua API. Có một khách đến muộn và một khách về sớm được mô phỏng bằng cách thay ngày thực tế sau quyết toán. Việc điều chỉnh giá hay hoàn tiền tự động cho hai trường hợp này nằm ngoài phạm vi kiểm thử.
4. Kế toán gọi 3 API tổng quan, công suất và doanh thu theo hạng phòng cho 4 kỳ. Python tính riêng từ bảng giá phòng, ngày dự kiến của kịch bản, dịch vụ và số tiền đã yêu cầu. Các ngày nhận phòng được tính, ngày trả phòng được loại khỏi tiền phòng. Dịch vụ theo ngày ghi phí và thanh toán theo ngày giao dịch. Ngày hôm nay được tính đến hết ngày theo logic dashboard.
5. SQL đọc lại giao dịch, số đêm, số phòng trùng, số dư ví và các hóa đơn đã trả phòng. Báo cáo tách dòng tiền khỏi doanh thu. Một chênh lệch giữa hai chỉ số này tự nó chưa đủ để kết luận có lỗi.

Đây là kiểm thử tuần tự trên HTTP và PostgreSQL. Redis, khóa phân tán, Kafka và tiến trình tự hết hạn được cách ly. Có 5 đơn chờ thanh toán VNPay, không kết nối tới cổng. Các khoản trả tại quầy dùng tiền mặt mô phỏng. Kết quả không đo tải đồng thời, không xác minh cổng thanh toán bên ngoài hay giao diện React đang chạy.
