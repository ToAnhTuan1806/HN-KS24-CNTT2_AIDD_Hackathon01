# PawCare Clinic — Functional Specification & Edge Cases

## 1. Context & Baseline Data
- Internal pet boarding management app (`pawcare-clinic`) using Spring Boot 3 + MySQL + React.
- System date: `TODAY = 2026-12-20` (from `PAWCARE_TODAY`).
- Seed data in `pawcare-clinic/database/init.sql` (9 stays):
  - `#1` Milo (`SMALL`, `2026-12-25`, 2 nights, 400,000, `BOOKED`)
  - `#2` Bong (`SMALL`, `2026-12-22`, 3 nights, 600,000, `BOOKED`)
  - `#3` Lucky (`LARGE`, `2026-12-20`, 2 nights, 500,000, `BOOKED`)
  - `#4` Kiki (`SMALL`, `2026-12-28`, 1 night, 200,000, `CANCELLED`)
  - `#5` Max (`LARGE`, `2026-12-15`, 2 nights, 500,000, `COMPLETED`)
  - `#6`–`#9` Su, Bi, Na, Xoai (`SMALL`, `2026-12-26`, 1 night, 200,000 each, `BOOKED` — full 4/4 SMALL capacity on `2026-12-26`).

---

## 2. Database Schema Design
### Table `stays`
| Column | Type | Default / Constraint | Purpose |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Stay ID |
| `pet_name` | `VARCHAR(100)` | `NOT NULL` | Pet name |
| `owner_name` | `VARCHAR(100)` | `NOT NULL` | Owner name |
| `kennel_type` | `VARCHAR(10)` | `NOT NULL` (`SMALL` / `LARGE`) | Kennel size |
| `check_in_date` | `DATE` | `NOT NULL` | Scheduled check-in date |
| `nights` | `INT` | `NOT NULL` (`1..30`) | Number of nights |
| `total_price` | `INT` | `NOT NULL` | Base price (`pricePerNight * nights`) |
| `status` | `VARCHAR(20)` | `NOT NULL DEFAULT 'BOOKED'` | `BOOKED`, `CANCELLED`, `COMPLETED` |
| `reschedule_count` | `INT` | `NOT NULL DEFAULT 0` | Count of reschedules (max 2) |
| `total_fee` | `INT` | `NOT NULL DEFAULT 0` | Accumulated reschedule fees (VND) |
| `discount` | `INT` | `NOT NULL DEFAULT 0` | Loyalty discount applied at completion |
| `final_amount` | `INT` | `NOT NULL DEFAULT 0` | `total_price + total_fee - discount` when `COMPLETED` |

*(Note: for seed stay `#5` which starts as `COMPLETED`, `final_amount` is initialized to `500000` so daily reports on `2026-12-15` remain consistent.)*

### Table `reschedule_logs`
| Column | Type | Constraint | Purpose |
|---|---|---|---|
| `id` | `BIGINT` | `AUTO_INCREMENT PRIMARY KEY` | Log ID |
| `stay_id` | `BIGINT` | `NOT NULL`, FK -> `stays(id)` | Related stay |
| `old_date` | `DATE` | `NOT NULL` | Previous check-in date |
| `new_date` | `DATE` | `NOT NULL` | Updated check-in date |
| `days_before` | `INT` | `NOT NULL` | `DAYS.between(TODAY, old_date)` |
| `fee` | `INT` | `NOT NULL` | Fee charged for this reschedule |
| `rescheduled_at` | `DATE` | `NOT NULL` | System date (`TODAY`) when rescheduled |

---

## 3. API Specification & Edge Cases

### Problem 1: Core Stay Management
1. **List & Filter Stays** — `GET /api/stays?petName=&status=`
   - Returns all stays ordered by `id ASC`.
   - `petName`: trim leading/trailing whitespace; case-insensitive substring match (e.g. `" milo "` matches `"Milo"`). Blank/omitted means no name filter.
   - `status`: optional; if provided (non-blank), must be one of `BOOKED`, `CANCELLED`, `COMPLETED` (case-sensitive or normalized? Trim; reject any value outside the 3 valid enum values with `400 {"error": "..."}`).
2. **Create Stay** — `POST /api/stays`
   - Request JSON: `{ petName, ownerName, kennelType, checkInDate, nights }`.
   - Validation (`400`):
     - `petName`, `ownerName`: required, non-blank after trim.
     - `kennelType`: required, must be `SMALL` (200,000 VND/night) or `LARGE` (250,000 VND/night).
     - `checkInDate`: required, strict `YYYY-MM-DD` valid calendar date (reject `2026-02-31`), must satisfy `checkInDate >= TODAY`.
     - `nights`: required integer in `[1, 30]` (reject null, non-integer/decimal, `< 1`, `> 30`).
   - Capacity check (`409`): max `4` `BOOKED` stays for the same `(checkInDate, kennelType)`. `SMALL` and `LARGE` are independent.
   - Success (`201`): compute `totalPrice = pricePerNight * nights`, `status = BOOKED`, persist to MySQL, return created stay.
3. **Cancel Stay** — `POST /api/stays/{id}/cancel`
   - Not found -> `404`.
   - Status is `CANCELLED` or `COMPLETED` -> `409`.
   - Success (`200`): keep row in MySQL, update `status = CANCELLED`, return updated stay.

### Problem 2: Reschedule Check-in Date & History
1. **Reschedule Stay** — `POST /api/stays/{id}/reschedule`
   - Request JSON: `{ newDate }`.
   - Validation & conflict order:
     - Validate `newDate` format (`YYYY-MM-DD`, strict calendar date) and `newDate >= TODAY` -> `400` if invalid.
     - Stay not found -> `404`.
     - Stay status != `BOOKED` -> `409`.
     - `newDate.equals(stay.checkInDate)` -> `400` (new date must differ from current check-in date).
     - `daysBefore = ChronoUnit.DAYS.between(TODAY, stay.checkInDate)`: if `daysBefore < 0` (past check-in date) -> `409`.
     - `rescheduleCount >= 2` -> `409` (max 2 reschedules per stay).
     - Capacity on `(newDate, stay.kennelType)` with status `BOOKED` >= 4 -> `409`.
   - Fee formula (based on `daysBefore = DAYS.between(TODAY, oldCheckInDate)`):
     - `daysBefore >= 3`: `0` VND
     - `daysBefore == 1 || daysBefore == 2`: `Math.round(totalPrice * 0.15)` (integer)
     - `daysBefore == 0`: `Math.round(totalPrice * 0.30)` (integer)
   - Persistence: update `checkInDate = newDate`, `rescheduleCount += 1`, `totalFee += fee`, insert `reschedule_logs` record (`oldDate`, `newDate`, `daysBefore`, `fee`, `rescheduledAt = TODAY`).
   - Response (`200`): `{ stay, fee, history }` where `history` is all reschedule logs of that stay ordered by `id ASC`.
2. **Get Reschedule History** — `GET /api/stays/{id}/reschedules`
   - Stay not found -> `404`.
   - Returns list of reschedule logs for stay `id` ordered by `id ASC`.

### Problem 3: Complete Stay (Loyalty Code) & Daily Report
1. **Complete Stay** — `POST /api/stays/{id}/complete`
   - Request JSON (optional body): `{ loyaltyCode }`.
   - Stay not found -> `404`.
   - Status != `BOOKED` (`CANCELLED` or `COMPLETED`) -> `409`.
   - Loyalty code rules:
     - `null` or blank -> `discount = 0`.
     - `"PAW10"` (after trim): valid only when `nights >= 2`; `discount = Math.min((int) Math.round(totalPrice * 0.10), 100_000)`.
     - Any other code, or `"PAW10"` when `nights < 2` -> `400`.
   - Compute `finalAmount = totalPrice + totalFee - discount`, set `status = COMPLETED`, persist `discount`, `finalAmount`, `status`.
   - Once `COMPLETED`, subsequent cancel or reschedule returns `409`.
   - Response (`200`): updated stay object.
2. **Daily Capacity & Revenue Report** — `GET /api/reports/daily?date=YYYY-MM-DD`
   - `date` is required and must be a strict valid `YYYY-MM-DD` date; missing or invalid -> `400`.
   - Response (`200`):
     - `date`: requested date
     - `capacity`: `{ small: { used, available, max: 4 }, large: { used, available, max: 4 } }` counting `BOOKED` stays on `date`.
     - `revenue`: computed from `COMPLETED` stays where `check_in_date == date`:
       - `completedCount`
       - `baseRevenue` (sum of `totalPrice`)
       - `rescheduleFeeRevenue` (sum of `totalFee`)
       - `totalDiscount` (sum of `discount`)
       - `netRevenue` (sum of `finalAmount`)

### Problem 4: Agent Diff Review (`sample-agent.diff`)
- Read-only inspection of `sample-agent.diff`; document the 3 critical bugs, real-world impact, and exact fixes in `submission.md`.

---

## 4. Explicit Non-Goals (Out of Scope)
- No authentication, authorization, or user management.
- No online payment gateway integration or email/SMS notifications.
- No soft-delete/hard-delete endpoint for stays (only status transition to `CANCELLED`).
- No editing of `sample-agent.diff` or changing default `PAWCARE_TODAY=2026-12-20`.
- No extra frontend CSS/state frameworks; keep the provided React + Vite setup lightweight.
