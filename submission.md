# PHIẾU NỘP BÀI – HACKATHON 01 (150 PHÚT)

- **Mã đề:** 01
- **Họ và tên:** Tô Anh Tuấn
- **Lớp:** CNTT2
- **Link repository GitHub:** https://github.com/ToAnhTuan1806/HN-KS24-CNTT2_AIDD_Hackathon01
- **Hệ điều hành:** Windows
- **Phiên bản Java, Gradle, Node:** Java 21.0.10 (Gradle toolchain Java 17), Gradle 9.8.0, Node v26.13.1

---

## 1. Tóm tắt quy trình AI-Driven & Tài liệu trong repository

Liệt kê đường dẫn các tệp quy ước, phân tích/đặc tả và kế hoạch bạn đã tạo trong repository:

```text
- AGENTS.md: Quy ước dự án cụ thể, kiểm chứng được (mốc ngày PAWCARE_TODAY=2026-12-20, đặt tên tiếng Anh, chuẩn lỗi {"error":"..."}, parse ngày STRICT, tách sức chứa SMALL/LARGE tối đa 4, cấm mở/commit .env và cấm sửa sample-agent.diff).
- docs/spec.md: Đặc tả đầy đủ schema MySQL (stays, reschedule_logs), hợp đồng REST API, quy tắc nghiệp vụ, các trường hợp biên của Vấn đề 1–3 và phạm vi không làm (Non-goals).
- docs/plan.md: Kế hoạch chia nhỏ 6 bước theo tiến độ commit kèm phạm vi tệp và tiêu chí kiểm chứng cho từng bước.
- Quy trình làm việc: Tạo .gitignore ở root và commit gốc starter-kit trước khi sửa -> lập tài liệu AGENTS.md + spec + plan -> triển khai tuần tự Vấn đề 1, 2, 3 kèm unit test (gradlew test) và build React (npm run build) sau mỗi bước -> chạy kiểm chứng thực tế trên MySQL 8 + Spring Boot 8080 + Vite 5173 và rà soát git diff --stat trước khi nộp.
```

---

## 2. Bằng chứng chạy thật – Vấn đề 1 (Quản lý đơn cốt lõi: Danh sách, Lọc, Tạo đơn, Huỷ đơn)

Dán đầu vào và kết quả chạy thực tế (cả ca thành công lẫn ca lỗi biên như tìm `" milo "`, trạng thái sai, đầy 4 chuồng, huỷ đơn đã huỷ):

```text
Môi trường kiểm chứng: Nạp mới pawcare-clinic/database/init.sql vào MySQL 8 (pawcare_db), khởi chạy Spring Boot cổng 8080 với PAWCARE_TODAY=2026-12-20.

[Health]
REQ: GET /api/health
RES: 200 {"ok":true,"today":"2026-12-20"}

[1.1] Xem toàn bộ danh sách (sắp xếp id ASC, 9 đơn mẫu)
REQ: GET /api/stays
RES: 200 [{"id":1,"petName":"Milo",...,"status":"BOOKED"}, ..., {"id":9,"petName":"Xoai",...,"status":"BOOKED"}] (đủ 9 đơn từ id 1..9)

[1.2] Lọc theo tên thú cưng " milo " (cắt khoảng trắng thừa, không phân biệt hoa/thường)
REQ: GET /api/stays?petName=%20milo%20
RES: 200 [{"id":1,"petName":"Milo","ownerName":"Nguyen Minh Anh","kennelType":"SMALL","checkInDate":"2026-12-25","nights":2,"totalPrice":400000,"status":"BOOKED","rescheduleCount":0,"totalFee":0,"discount":0,"finalAmount":0}]

[1.3] Lọc theo trạng thái BOOKED
REQ: GET /api/stays?status=BOOKED
RES: 200 (trả về đúng 7 đơn BOOKED: id #1, #2, #3, #6, #7, #8, #9)

[1.4] Từ chối trạng thái không hợp lệ -> 400
REQ: GET /api/stays?status=INVALID
RES: 400 {"error":"Invalid status. Allowed values: BOOKED, CANCELLED, COMPLETED"}

[1.5] Tạo đơn ngày lịch không tồn tại (2026-02-31) -> 400
REQ: POST /api/stays
BODY: {"petName":"Lu","ownerName":"An","kennelType":"SMALL","checkInDate":"2026-02-31","nights":2}
RES: 400 {"error":"checkInDate must be a valid calendar date in YYYY-MM-DD format"}

[1.6] Tạo đơn ngày trước TODAY (2026-12-19) -> 400
REQ: POST /api/stays
BODY: {"petName":"Lu","ownerName":"An","kennelType":"SMALL","checkInDate":"2026-12-19","nights":2}
RES: 400 {"error":"checkInDate cannot be before TODAY (2026-12-20)"}

[1.7] Tạo đơn số đêm ngoài [1..30] (nights=31) -> 400
REQ: POST /api/stays
BODY: {"petName":"Lu","ownerName":"An","kennelType":"SMALL","checkInDate":"2026-12-24","nights":31}
RES: 400 {"error":"nights must be an integer between 1 and 30"}

[1.8] Chặn đầy 4 chuồng SMALL ngày 2026-12-26 -> 409
REQ: POST /api/stays
BODY: {"petName":"Pug","ownerName":"Binh","kennelType":"SMALL","checkInDate":"2026-12-26","nights":1}
RES: 409 {"error":"Kennel SMALL is at full capacity (4/4) on 2026-12-26"}

[1.9] Tạo đơn chuồng LARGE cùng ngày 2026-12-26 (tách sức chứa) -> 201
REQ: POST /api/stays
BODY: {"petName":"Corgi","ownerName":"Nguyen An","kennelType":"LARGE","checkInDate":"2026-12-26","nights":2}
RES: 201 {"id":10,"petName":"Corgi","ownerName":"Nguyen An","kennelType":"LARGE","checkInDate":"2026-12-26","nights":2,"totalPrice":500000,"status":"BOOKED","rescheduleCount":0,"totalFee":0,"discount":0,"finalAmount":0}

[1.10] Huỷ đơn #10 (giữ nguyên dòng trong MySQL, chỉ chuyển CANCELLED) -> 200
REQ: POST /api/stays/10/cancel
RES: 200 {"id":10,"petName":"Corgi","ownerName":"Nguyen An","kennelType":"LARGE","checkInDate":"2026-12-26","nights":2,"totalPrice":500000,"status":"CANCELLED","rescheduleCount":0,"totalFee":0,"discount":0,"finalAmount":0}

[1.11] Huỷ đơn đã CANCELLED (#4), đơn COMPLETED (#5), đơn không tồn tại (#999)
REQ: POST /api/stays/4/cancel   -> RES: 409 {"error":"Only BOOKED stays can be cancelled"}
REQ: POST /api/stays/5/cancel   -> RES: 409 {"error":"Only BOOKED stays can be cancelled"}
REQ: POST /api/stays/999/cancel -> RES: 404 {"error":"Stay not found"}
```

---

## 3. Bằng chứng chạy thật – Vấn đề 2 (Đổi ngày nhận chuồng & Lịch sử đổi lịch)

Dán đầu vào và kết quả chạy thực tế (phí 0%, phí 15%, phí 30%, chặn lần 3, chặn đầy 4 chỗ cùng loại, lịch sử đổi):

```text
[2.1] Phí 0% (>= 3 ngày): đổi đơn #1 Milo (2026-12-25, báo trước 5 ngày) -> 2026-12-27
REQ: POST /api/stays/1/reschedule
BODY: {"newDate":"2026-12-27"}
RES: 200 {"stay":{"id":1,"petName":"Milo","ownerName":"Nguyen Minh Anh","kennelType":"SMALL","checkInDate":"2026-12-27","nights":2,"totalPrice":400000,"status":"BOOKED","rescheduleCount":1,"totalFee":0,"discount":0,"finalAmount":0},"fee":0,"history":[{"id":1,"stayId":1,"oldDate":"2026-12-25","newDate":"2026-12-27","daysBefore":5,"fee":0,"rescheduledAt":"2026-12-20"}]}

[2.2] Đổi lần 2 cho đơn #1 Milo (2026-12-27 -> 2026-12-28, báo trước 7 ngày, phí 0%)
REQ: POST /api/stays/1/reschedule
BODY: {"newDate":"2026-12-28"}
RES: 200 {"stay":{"id":1,"petName":"Milo",...,"checkInDate":"2026-12-28","rescheduleCount":2,"totalFee":0,...},"fee":0,"history":[{"id":1,"stayId":1,"oldDate":"2026-12-25","newDate":"2026-12-27","daysBefore":5,"fee":0,"rescheduledAt":"2026-12-20"},{"id":2,"stayId":1,"oldDate":"2026-12-27","newDate":"2026-12-28","daysBefore":7,"fee":0,"rescheduledAt":"2026-12-20"}]}

[2.3] Chặn đổi lần thứ 3 cho đơn #1 Milo -> 409
REQ: POST /api/stays/1/reschedule
BODY: {"newDate":"2026-12-29"}
RES: 409 {"error":"Maximum reschedule limit (2) reached"}

[2.4] Phí 15% (1–2 ngày): đổi đơn #2 Bong (2026-12-22, 600.000 VND, báo trước 2 ngày) -> 2026-12-29
REQ: POST /api/stays/2/reschedule
BODY: {"newDate":"2026-12-29"}
RES: 200 {"stay":{"id":2,"petName":"Bong","ownerName":"Tran Quoc Bao","kennelType":"SMALL","checkInDate":"2026-12-29","nights":3,"totalPrice":600000,"status":"BOOKED","rescheduleCount":1,"totalFee":90000,"discount":0,"finalAmount":0},"fee":90000,"history":[{"id":3,"stayId":2,"oldDate":"2026-12-22","newDate":"2026-12-29","daysBefore":2,"fee":90000,"rescheduledAt":"2026-12-20"}]}

[2.5] Chặn đầy 4 chỗ cùng loại SMALL khi đổi #2 Bong sang 2026-12-26 -> 409
REQ: POST /api/stays/2/reschedule
BODY: {"newDate":"2026-12-26"}
RES: 409 {"error":"Kennel SMALL is at full capacity (4/4) on 2026-12-26"}

[2.6] Phí 30% (0 ngày) & tách sức chứa LARGE: đổi #3 Lucky (LARGE, 2026-12-20, 500.000 VND) sang 2026-12-26 -> 200
REQ: POST /api/stays/3/reschedule
BODY: {"newDate":"2026-12-26"}
RES: 200 {"stay":{"id":3,"petName":"Lucky","ownerName":"Le Thu Ha","kennelType":"LARGE","checkInDate":"2026-12-26","nights":2,"totalPrice":500000,"status":"BOOKED","rescheduleCount":1,"totalFee":150000,"discount":0,"finalAmount":0},"fee":150000,"history":[{"id":4,"stayId":3,"oldDate":"2026-12-20","newDate":"2026-12-26","daysBefore":0,"fee":150000,"rescheduledAt":"2026-12-20"}]}

[2.7] Các ca lỗi biên trạng thái, không tồn tại và ngày mới không hợp lệ
REQ: POST /api/stays/4/reschedule {"newDate":"2026-12-29"}   -> RES: 409 {"error":"Only BOOKED stays can be rescheduled"}
REQ: POST /api/stays/5/reschedule {"newDate":"2026-12-29"}   -> RES: 409 {"error":"Only BOOKED stays can be rescheduled"}
REQ: POST /api/stays/999/reschedule {"newDate":"2026-12-29"} -> RES: 404 {"error":"Stay not found"}
REQ: POST /api/stays/2/reschedule {"newDate":"2026-02-31"}   -> RES: 400 {"error":"newDate must be a valid calendar date in YYYY-MM-DD format"}
REQ: POST /api/stays/2/reschedule {"newDate":"2026-12-19"}   -> RES: 400 {"error":"newDate cannot be before TODAY (2026-12-20)"}
REQ: POST /api/stays/2/reschedule {"newDate":"2026-12-29"}   -> RES: 400 {"error":"newDate must be different from current checkInDate"}

[2.8] Kiểm chứng lịch sử đổi lịch qua API & bảng MySQL reschedule_logs
REQ: GET /api/stays/1/reschedules
RES: 200 [{"id":1,"stayId":1,"oldDate":"2026-12-25","newDate":"2026-12-27","daysBefore":5,"fee":0,"rescheduledAt":"2026-12-20"},{"id":2,"stayId":1,"oldDate":"2026-12-27","newDate":"2026-12-28","daysBefore":7,"fee":0,"rescheduledAt":"2026-12-20"}]

MySQL (SELECT * FROM reschedule_logs ORDER BY id):
id | stay_id | old_date   | new_date   | days_before | fee    | rescheduled_at
1  | 1       | 2026-12-25 | 2026-12-27 | 5           | 0      | 2026-12-20
2  | 1       | 2026-12-27 | 2026-12-28 | 7           | 0      | 2026-12-20
3  | 2       | 2026-12-22 | 2026-12-29 | 2           | 90000  | 2026-12-20
4  | 3       | 2026-12-20 | 2026-12-26 | 0           | 150000 | 2026-12-20
```

---

## 4. Bằng chứng chạy thật – Vấn đề 3 (Hoàn tất đơn với PAW10 & Báo cáo theo ngày)

Dán đầu vào và kết quả chạy thực tế (hoàn tất đơn #2 có PAW10, từ chối mã sai/đơn 1 đêm, báo cáo ngày 2026-12-29 & 2026-12-26):

```text
[3.1] Hoàn tất đơn #2 Bong (3 đêm, giá gốc 600.000, phí đổi 90.000) với PAW10 -> giảm 60.000, thực thu 630.000
REQ: POST /api/stays/2/complete
BODY: {"loyaltyCode":"PAW10"}
RES: 200 {"id":2,"petName":"Bong","ownerName":"Tran Quoc Bao","kennelType":"SMALL","checkInDate":"2026-12-29","nights":3,"totalPrice":600000,"status":"COMPLETED","rescheduleCount":1,"totalFee":90000,"discount":60000,"finalAmount":630000}

[3.2] Từ chối mã sai và từ chối PAW10 cho đơn 1 đêm (#6 Su) -> 400
REQ: POST /api/stays/6/complete {"loyaltyCode":"VIP50"} -> RES: 400 {"error":"Invalid loyaltyCode"}
REQ: POST /api/stays/6/complete {"loyaltyCode":"PAW10"} -> RES: 400 {"error":"loyaltyCode PAW10 requires a stay of at least 2 nights"}

[3.3] Kiểm chứng trần giảm giá tối đa 100.000 VND (tạo đơn #11 Rex 10 đêm LARGE = 2.500.000 ngày 2026-12-30)
REQ: POST /api/stays {"petName":"Rex","ownerName":"Minh","kennelType":"LARGE","checkInDate":"2026-12-30","nights":10}
RES: 201 {"id":11,...,"totalPrice":2500000,"status":"BOOKED",...}
REQ: POST /api/stays/11/complete {"loyaltyCode":"PAW10"}
RES: 200 {"id":11,"petName":"Rex","ownerName":"Minh","kennelType":"LARGE","checkInDate":"2026-12-30","nights":10,"totalPrice":2500000,"status":"COMPLETED","rescheduleCount":0,"totalFee":0,"discount":100000,"finalAmount":2400000}

[3.4] Chặn huỷ và đổi lịch sau khi đơn #2 đã COMPLETED -> 409
REQ: POST /api/stays/2/cancel                                -> RES: 409 {"error":"Only BOOKED stays can be cancelled"}
REQ: POST /api/stays/2/reschedule {"newDate":"2026-12-31"}   -> RES: 409 {"error":"Only BOOKED stays can be rescheduled"}

[3.5] Báo cáo ngày 2026-12-29 (1 đơn COMPLETED #2: doanh thu gốc 600k, phí đổi 90k, giảm giá 60k, thực thu 630k)
REQ: GET /api/reports/daily?date=2026-12-29
RES: 200 {"date":"2026-12-29","capacity":{"small":{"used":0,"available":4,"max":4},"large":{"used":0,"available":4,"max":4}},"revenue":{"completedCount":1,"baseRevenue":600000,"rescheduleFeeRevenue":90000,"totalDiscount":60000,"netRevenue":630000}}

[3.6] Báo cáo ngày 2026-12-26 (công suất SMALL 4/4 trống 0, LARGE 1/4 trống 3; 0 đơn COMPLETED)
REQ: GET /api/reports/daily?date=2026-12-26
RES: 200 {"date":"2026-12-26","capacity":{"small":{"used":4,"available":0,"max":4},"large":{"used":1,"available":3,"max":4}},"revenue":{"completedCount":0,"baseRevenue":0,"rescheduleFeeRevenue":0,"totalDiscount":0,"netRevenue":0}}

[3.7] Báo cáo ngày thiếu tham số / sai ngày lịch -> 400
REQ: GET /api/reports/daily                 -> RES: 400 {"error":"date is required (YYYY-MM-DD)"}
REQ: GET /api/reports/daily?date=2026-02-31 -> RES: 400 {"error":"date must be a valid calendar date in YYYY-MM-DD format"}

[3.8] Kiểm chứng proxy Vite (cổng 5173 -> Backend 8080) & dữ liệu bền vững MySQL
- GET http://localhost:5173/ -> 200 OK
- GET http://localhost:5173/api/health -> {"ok":true,"today":"2026-12-20"}
- GET http://localhost:5173/api/reports/daily?date=2026-12-29 -> khớp 100% (netRevenue: 630000)
- MySQL stays còn nguyên dòng #10 (CANCELLED), #2 (COMPLETED, discount=60000, final_amount=630000), #11 (COMPLETED, discount=100000, final_amount=2400000).
```

---

## 5. Phản biện mã agent – Vấn đề 4 (`sample-agent.diff`)

| STT | Vị trí / Đoạn mã lỗi | Hậu quả khi chạy thực tế | Cách sửa đúng |
| --- | --- | --- | --- |
| 1 | `StayService.cancelStay` (dòng 9–11 của diff): đã xoá mất khối kiểm tra `if (stay.getStatus() != StayStatus.BOOKED) { throw new ApiException(HttpStatus.CONFLICT, ...); }` trước khi gán `stay.setStatus(StayStatus.CANCELLED)`. | Đơn đã `COMPLETED` hoặc `CANCELLED` vẫn bị huỷ thành công (`200 OK`) thay vì trả lỗi `409 Conflict`. Nếu huỷ nhầm đơn đã `COMPLETED`, báo cáo doanh thu ngày sẽ mất đơn đã thanh toán và sai lệch lịch sử trạng thái. | Khôi phục kiểm tra trạng thái trước khi cập nhật: chỉ cho phép huỷ khi `stay.getStatus() == StayStatus.BOOKED`, ngược lại ném `ApiException(HttpStatus.CONFLICT, "Only BOOKED stays can be cancelled")`. |
| 2 | `StayService.rescheduleStay` (dòng 27 của diff): `long usedCapacity = stayRepository.countByCheckInDateAndStatus(newDate, StayStatus.BOOKED);` không truyền `stay.getKennelType()`. | Đếm gộp cả `SMALL` và `LARGE` vào cùng hạn mức 4 chuồng/ngày. Khi ngày `2026-12-26` đã đầy 4/4 chuồng `SMALL`, đơn chuồng `LARGE` (như đơn #3 Lucky) dù còn 4/4 chỗ trống vẫn bị chặn nhầm `409 Conflict`; hoặc khi có 2 `SMALL` + 2 `LARGE` thì cả hai loại đều bị khoá sớm. | Đổi sang truy vấn theo đủ 3 điều kiện `(checkInDate, kennelType, status)`: `stayRepository.countByCheckInDateAndKennelTypeAndStatus(newDate, stay.getKennelType(), StayStatus.BOOKED)`. |
| 3 | `StayService.rescheduleStay` (dòng 32 & dòng 41 của diff): (a) Tính `long daysBefore = ChronoUnit.DAYS.between(stay.getCheckInDate(), newDate);` lấy khoảng cách giữa ngày cũ và ngày mới thay vì từ `TODAY` đến ngày cũ, đồng thời thiếu kiểm tra `newDate < TODAY`, `newDate.equals(oldDate)` (`400`) và đơn quá hạn `daysBefore < 0` (`409`); (b) Dòng 41 không lưu bản ghi vào bảng `reschedule_logs` mà trả cứng `List.of()`. | (a) Tính sai hoàn toàn phí đổi lịch — ví dụ đơn #3 Lucky (`checkInDate = 2026-12-20`, đổi ngay trong ngày `TODAY = 2026-12-20`) dời sang `2026-12-26` sẽ ra `daysBefore = 6` -> phí `0 VND` thay vì `30% = 150.000 VND`; nếu dời sang ngày sớm hơn sẽ ra số âm và bị tính `0 VND`, thậm chí cho phép đổi về quá khứ hoặc trùng ngày cũ. (b) Mất hoàn toàn lịch sử đổi lịch trong MySQL, phản hồi luôn trả danh sách rỗng `[]` và tải lại trang không có dữ liệu lịch sử. | (a) Kiểm tra `newDate.isBefore(today)` và `newDate.equals(oldDate)` trả `400`; tính `long daysBefore = ChronoUnit.DAYS.between(today, stay.getCheckInDate())` và nếu `daysBefore < 0` trả `409`; áp biểu phí 0% (`>=3`), 15% (`1..2`), 30% (`0`). (b) Tạo và lưu bản ghi `RescheduleLog(stayId, oldDate, newDate, daysBefore, fee, today)` qua `rescheduleLogRepository.save(log)`, sau đó truy vấn `findByStayIdOrderByIdAsc(stayId)` để trả trong `RescheduleResponse`. |

---

## 6. Rà soát thay đổi, Build React & Lịch sử Git

Dán kết quả `git log --oneline`, `git diff --stat` (hoặc `git log --stat -n 3`), `git status` và kết quả `npm run build` ở `frontend/`:

```text
--- git log --oneline (trước commit nộp submission.md) ---
69254a7 feat: hoàn thiện vấn đề 3 hoàn tất đơn PAW10 và báo cáo ngày
d6b2719 feat: hoàn thiện vấn đề 2 đổi ngày nhận chuồng và lịch sử đổi lịch
5df76ff feat: hoàn thiện vấn đề 1 quản lý đơn lưu trú cốt lõi
ba772af docs: add project rules, functional spec, and implementation plan
8254c48 chore: initial starter-kit

--- git diff --stat 8254c48..HEAD ---
 AGENTS.md                                          |  30 ++
 docs/plan.md                                       |  10 +
 docs/spec.md                                       | 124 +++++++
 pawcare-clinic/backend/build.gradle                |   1 +
 .../com/pawcare/controller/ReportController.java   |  23 ++
 .../com/pawcare/controller/StayController.java     |  66 ++++
 .../java/com/pawcare/dto/CompleteStayRequest.java  |   3 +
 .../java/com/pawcare/dto/CreateStayRequest.java    |   8 +
 .../java/com/pawcare/dto/DailyReportResponse.java  |  20 ++
 .../java/com/pawcare/dto/RescheduleResponse.java   |   7 +
 .../java/com/pawcare/dto/RescheduleStayRequest.java|   3 +
 .../main/java/com/pawcare/entity/KennelType.java   |  16 +
 .../java/com/pawcare/entity/RescheduleLog.java     |  91 ++++++
 .../src/main/java/com/pawcare/entity/Stay.java     | 150 +++++++++
 .../main/java/com/pawcare/entity/StayStatus.java   |   7 +
 .../java/com/pawcare/exception/ApiException.java   |  16 +
 .../pawcare/exception/GlobalExceptionHandler.java  |  28 ++
 .../repository/RescheduleLogRepository.java        |   9 +
 .../com/pawcare/repository/StayRepository.java     |  27 ++
 .../main/java/com/pawcare/service/StayService.java | 313 ++++++++++++++++++
 .../src/main/resources/application.properties      |   1 +
 .../java/com/pawcare/service/StayServiceTest.java  | 342 ++++++++++++++++++++
 pawcare-clinic/database/init.sql                   |  19 +-
 pawcare-clinic/frontend/src/App.jsx                | 355 +++++++++++++++++++--
 pawcare-clinic/frontend/src/styles.css             |   6 +
 25 files changed, 1653 insertions(+), 22 deletions(-)

--- Kiểm tra an toàn kho mã ---
- git ls-files | Select-String "\.env" -> chỉ có pawcare-clinic/.env.example (KHÔNG có .env)
- git diff 8254c48 -- sample-agent.diff -> rỗng (không sửa sample-agent.diff)
- Không commit build/, .gradle/, node_modules/, dist/, .idea/

--- Kết quả npm run build (pawcare-clinic/frontend) ---
> pawcare-frontend@1.0.0 build
> vite build

vite v5.4.21 building for production...
transforming...
✓ 31 modules transformed.
rendering chunks...
computing gzip size...
dist/index.html                   0.42 kB │ gzip:  0.28 kB
dist/assets/index-BL-BkXxZ.css    1.31 kB │ gzip:  0.56 kB
dist/assets/index-DVjg3gvM.js   152.50 kB │ gzip: 48.69 kB
✓ built in 302ms

--- Kết quả ./gradlew.bat test (pawcare-clinic/backend) ---
BUILD SUCCESSFUL (toàn bộ unit test Vấn đề 1, 2, 3 đều PASS)
```
