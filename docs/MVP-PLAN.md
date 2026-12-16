# MVP plan — Barbershop SaaS

MVP goal: close a full month of the barbershop in the system, with the split approved by both partners,
without using Excel. Business rules, naming and conventions: see `CLAUDE.md`.

Run the phases in order. Every phase ends with `./mvnw verify` passing.

---

## Phase 0 — Repository foundation

- [x] Create the folder layout described in `CLAUDE.md` and a `.gitignore` for Java and `.env`.
- [x] Maven project at the repository root: Spring Boot 3 (Java 17, Maven) with web, validation, data-jpa, security,
      oauth2-resource-server, flyway, postgresql, actuator and testcontainers. Base package `ao.barbershop`.
- [x] `application.yml` with profiles `dev` (points to `docker-compose.yml`) and `test` (Testcontainers).
- [x] Migration `V1__base.sql` with the `tenant` table.
- [x] `infra/keycloak/realm-barbershop.json`: realm `barbershop`, clients `barbershop-web` (public, PKCE) and
      `barbershop-api` (bearer-only), roles `PARTNER`, `MANAGER`, `CASHIER`, `PROFESSIONAL`, a mapper that puts
      the `tenant_id` user attribute in the token, 2 test tenants with one user per role.
      Mount the file in the compose Keycloak with `--import-realm`.
- [x] `README.md` with a 5-step startup guide.

**Acceptance:** `docker compose up -d` + `./mvnw spring-boot:run` start with no errors; `/actuator/health`
returns UP; logging in to Keycloak with a test user works.

## Phase 1 — Tenant, security and audit (`shared`, `company`)

- [x] `TenantContext` filled from the JWT `tenant_id` claim; a request without the claim → 403.
- [x] Hibernate filter `tenantFilter` enabled automatically on each request; base entity `TenantEntity`
      with `tenant_id` set in `@PrePersist` from the context.
- [x] Map Keycloak roles to `GrantedAuthority` (`ROLE_PARTNER`, ...).
- [x] Entities `AppUser` and `UserRole`; `GET /api/v1/me` returns the current user and roles.
- [x] `audit_log` and a reusable `AuditService`.
- [x] Global error handling with `ProblemDetail`.

**Acceptance:** an integration test with two tenants proves A cannot see B's data; tests prove that a request
without a token returns 401 and one without a tenant claim returns 403.

## Phase 2 — Master data (`partners`, `professionals`, `catalog`, `expenses`, `closing`)

- [x] CRUD for partners (linked to a user, active/inactive).
- [x] CRUD for professionals: specialty, pay type (only `COMMISSION` for now), optional user.
- [x] CRUD for services: name, category, price, duration.
- [x] CRUD for expense categories with type `FIXED`/`VARIABLE` and default envelope (`EXPENSES` or `RENT`).
- [x] `split_rule`: create a rule set with `valid_from`; validate the sum = 100.00%; destination `PARTNER`
      requires `partner_id`. Seed for the test tenants: 40/20/20/15/5.
- [x] Permissions: `PARTNER` and `MANAGER` write; `CASHIER` and `PROFESSIONAL` only read services.

**Acceptance:** validation tests (rule sets adding up to 99% or 101% are rejected with 422);
permission tests per role.

## Phase 3 — Visits (`visits`)

- [x] Record a visit: professional, service items (price copied at the time), optional customer,
      payment method (`CASH`, `CARD`, `BANK_TRANSFER`, `MULTICAIXA_EXPRESS`), date/time.
- [x] Void a visit (with reason, audited); visits are never deleted.
- [x] List with filters (period, professional); `PROFESSIONAL` sees only their own.
- [x] Current-month summary per professional (total billed and estimated 40% share).
- [x] Block creating/changing visits in `CLOSED` periods.

**Acceptance:** tests for total calculation, voiding and the closed-period lock.

## Phase 4 — Expenses and envelopes (`expenses`)

- [x] Record an expense: category, amount, date, description, envelope (defaults to the category's).
- [x] Upload the receipt to MinIO (one bucket prefix per tenant), store `receipt_key`;
      download through a temporary pre-signed URL.
- [x] Recurring expenses (e.g. rent): model + scheduled job that creates the expense on the 1st of each month,
      idempotent.
- [x] `envelope_movement` and a balance endpoint per envelope (opening balance, ins, outs, current balance).
- [x] Block changes in `CLOSED` periods.

**Acceptance:** tests for recurrence (running the job twice creates no duplicates) and envelope balances.

## Phase 5 — Monthly closing (`closing`) — the core of the product

- [x] Pure `SplitCalculator` (no Spring, no database): takes revenue per professional, rules and advances,
      returns the closing lines. Full unit-test coverage.
- [x] Required tests: the example in `CLAUDE.md`; a month with no revenue; rounding with amounts that do not
      divide evenly (lines add up to revenue); a partner who is also a professional; an advance larger than the share.
- [x] `MonthlyClosingService`: calculate/recalculate (`OPEN`), submit (`PENDING_APPROVAL`), approve per
      `PARTNER`, close once every partner has approved. Writes `closing_line`, `rules_snapshot`, envelope movements.
- [x] Recalculating never duplicates lines or movements.
- [x] Endpoints and a per-person statement (what each partner and professional receives in the month).

**Acceptance:** the tests above pass; an integration test closes a month end to end with seed data.

## Phase 6 — Frontend

Done; the web app now lives in its own repository,
[`barbershop-saas`](https://github.com/vunge7/barbershop-saas).

## Phase 7 — Packaging

- [x] `Dockerfile` (multi-stage, JRE 17 image).
- [x] Enable the `api` service in `docker-compose.yml`; variables in `.env` (`.env.example` in the repo).
- [x] PostgreSQL backup script (daily `pg_dump`).

**Acceptance:** `docker compose up -d --build` brings up the whole stack and the web app's flow works against it.

## Phase 8 — Loans and advances

Advances already existed in the API (Phase 5); they had no screen in the web app.

- [x] `loan` and `loan_repayment` (`V9__loans.sql`); envelope movements with reference `LOAN` / `LOAN_REPAYMENT`.
- [x] Loan from a partner or a third party, credited to an envelope; repayments debit it, limited to the
      envelope's available balance and to the amount owed; status `OUTSTANDING` → `REPAID`.
- [x] `/api/v1/loans` (list, get, create, delete, repay, delete repayment) for `PARTNER` and `MANAGER`; audited;
      blocked in `CLOSED` periods.
- [x] Cash report: `loans`, `loanRepayments`, `loansOutstanding`; `cash = envelopes + owedToPeople` still holds.
- [x] Web app: "Caixa" screen to record advances and loans (in `barbershop-saas`).

**Acceptance:** `LoanIT` (envelope credit/debit, limits, closed period, tenant isolation, roles, audit, cash).

**Assumptions:** a partner's loan does not enter the closing; repayments are recorded by hand; loans and
repayments are not edited (delete and record again, like advances).

## After the MVP — requests from the shop

- [x] Income per payment method for a date range (`GET /visits/by-payment-method`): the day's totals on the
      visits page and the month's on the dashboard.
- [x] Expenses return the name of the user who recorded them (`createdByName`; empty for recurring ones).
- [x] Photo of the payment receipt on visits (`POST/GET /visits/{id}/receipt`, stored like expense receipts).
      Rule agreed with the shop: the web app requires the photo for non-cash visits (card, transfer,
      Multicaixa Express) and for every expense; the API accepts it in a second request, so it can also be
      attached later (e.g. to expenses generated from recurring ones).

## Phase 9 — Daily cash register (`cashregister`)

Requested by the shop: open the register in the morning with a change float, close it at night by counting the
cash, and see the whole day in one report.

- [x] `cash_session` (`V12__cash_register.sql`): one per day, `OPEN` → `CLOSED`, opening float, counted cash,
      expected cash, difference and notes; `in_cash` on expenses, advances, loans and repayments; `voided_at` and
      `voided_by` on visits (backfilled from `audit_log`).
- [x] Day lock (`shared/period/DayLock`): `PeriodGuard.checkOpen` also refuses a day whose register is `CLOSED`, so
      visits, expenses, advances, loans and repayments of that day can't be created, changed, voided or deleted.
      A void also needs today's register open, because it counts on the day it is made.
- [x] `/api/v1/cash-sessions/{date}` (report), `/open`, `/close` for `PARTNER`, `MANAGER`, `CASHIER`; `/reopen`
      (with a reason) for `PARTNER` and `MANAGER`; all audited (`OPEN`, `CLOSE`, `REOPEN`).
- [x] Report: services attended, income per payment method, production per professional with the day's advances,
      advances, loans and repayments, expenses, voids, and the drawer (expected cash).
- [x] Web app: "Dia" tab on the "Caixa" screen and an "Em numerário" option on the forms (in `barbershop-saas`).

**Acceptance:** `CashRegisterIT` (report and drawer, closed-day lock and reopen, voids by day, opening rules,
recurring expenses on a closed day, roles, tenant isolation) and `CashSessionTest`.

**Assumptions:** recording visits does not require an open register; generated recurring expenses (never cash)
respect only the month lock, since they can be generated late for a day already closed; deleted expenses, advances
and loans leave the report (they stay in `audit_log`); the change float suggested for a day is the counted cash of
the last closed day.

## Phase 10 — Salaried professionals (`closing`)

Requested by the shop: some professionals only get a fixed monthly salary, and the split must show a single salaries
share next to the partners.

- [x] `SALARIES` rule (`V13__salaries.sql`): professional + monthly `amount`, in the rule set (validity, history, audit
      and closed-month protection come from there), outside the 100%.
- [x] `SplitCalculator`: base rate over what the salaried professionals billed → one `SALARIES` line; salaries per
      person in `Result.salaries`, so the split lines still add up to the revenue.
- [x] Closing: `salaries` next to `lines`, statement, payment of each salary; `SALARIES` envelope credited with the
      share (`CLOSING`) and debited with the month's salaries (`SALARY`); alerts for a negative envelope, advances
      above the salary and an inactive professional who still has a salary.
- [x] Visit summary: `salaried` on each row (no estimated commission).
- [x] Web app (in `barbershop-saas`): salary on the split rules screen, salaries on the closing and the new envelope.
      Publish it before the first salary is recorded.

**Acceptance:** `SplitCalculatorTest`, `SplitRulesIT`, `ClosingIT`, `CashReportIT` (cash = envelopes + owed).

**Assumptions:** the expenses (15%) and rent (5%) shares stay; the salary is always a full month, taken from the rules
in force on the 1st; it is due even if the envelope is short, so during an open month the envelope can be negative until
enough revenue comes in; a month with no visits only accrues salaries once its closing is calculated;
`professional.pay_type` stays unused.

---

## Open decisions (use the default until answered)

| Question | Default |
| --- | --- |
| Professionals' 40%: per individual production or a shared pool? | Per individual production |
| Expenses above 15%: who covers the gap? | Negative envelope balance carries over + alert |
| Does a partner also work as a professional? | Supported: gets both lines |
| Monthly rent amount | Configurable recurring expense; alert when the `RENT` envelope goes negative |
| Salaries above what the salaried professionals bring in: who covers the gap? | Negative `SALARIES` envelope balance carries over + alert |
| Can professionals see total revenue? | No, only their own amounts |

## Out of MVP scope (do not build yet)

Materials stock, product sales, online booking, WhatsApp/SMS notifications,
AGT invoicing, SaaS plans and billing, multiple branches.
