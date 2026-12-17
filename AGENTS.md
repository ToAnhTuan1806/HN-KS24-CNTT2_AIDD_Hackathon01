# AGENTS.md — Project Rules for PawCare Clinic

## 1. Tech Stack & Runtime Conventions
- **Backend:** Java 17, Spring Boot 3.3.5, Gradle, Spring Data JPA, MySQL 8 (`pawcare_db`), port `8080`.
- **Frontend:** React 18 + Vite 5, port `5173`, proxying `/api/*` to `http://localhost:8080`.
- **System Date (`TODAY`):** Always inject from `${pawcare.today:2026-12-20}` (env var `PAWCARE_TODAY`). Never call `LocalDate.now()` for business rules and never alter the default `2026-12-20`.

## 2. Naming & Code Structure
- All new files, classes, methods, variables, JSON fields, and MySQL columns must use meaningful English names.
  - MySQL tables/columns: `snake_case` (`stays`, `reschedule_logs`, `check_in_date`, `reschedule_count`, `total_fee`, `final_amount`).
  - Java packages under `com.pawcare`: `config`, `controller`, `dto`, `entity`, `exception`, `repository`, `service`.
  - JSON fields & JS identifiers: `camelCase`.
- Keep frontend changes minimal inside `pawcare-clinic/frontend/src/` without adding unnecessary third-party packages.

## 3. API Error & Validation Contract
- Every business or validation error (`400 Bad Request`, `404 Not Found`, `409 Conflict`) must return JSON in the exact format: `{"error": "<clear message>"}` via a centralized `@RestControllerAdvice`.
- Date parsing must use `DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT)` so invalid calendar dates like `2026-02-31` always return `400`.
- Cancelling a stay must update `status` to `CANCELLED` in place — never delete rows from `stays`.
- Capacity checks must count `BOOKED` stays grouped by `(check_in_date, kennel_type)` with maximum `4` per kennel type (`SMALL` and `LARGE` counted separately).

## 4. Security & Repository Hygiene (Hard Rules)
- **NEVER** open, read, print, modify, or commit `pawcare-clinic/.env`.
- **NEVER** modify `sample-agent.diff` (read-only input for Problem 4).
- **NEVER** commit `build/`, `.gradle/`, `node_modules/`, `dist/`, `.idea/`, or database passwords.

## 5. Verification Before Every Commit
1. Backend compiles and passes unit/integration checks (`gradlew test` in `pawcare-clinic/backend`).
2. Frontend builds cleanly (`npm run build` in `pawcare-clinic/frontend`).
3. Live API + MySQL checks match actual output (no fabricated results in `submission.md`).
4. Review `git diff --stat` and `git status` to ensure zero out-of-scope edits and clean working tree.
