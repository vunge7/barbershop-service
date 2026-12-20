# Barbershop SaaS — agent instructions

Multi-tenant SaaS to run a barbershop and beauty salon: professionals, service visits, expenses and the
automatic split of monthly revenue between professionals, partners, expenses and rent.
Personal project (not part of DVML).

This repository holds the API and the infrastructure. The web app (Next.js on Vercel) lives in
https://github.com/vunge7/barbershop-saas and has its own `CLAUDE.md`; it calls this API only from its server.

The execution plan is in `docs/MVP-PLAN.md`. Work one phase at a time, in order.

## Language rules

| What | Language |
| --- | --- |
| Packages, classes, methods, variables, tables, columns, enums, endpoints | English |
| Documentation (`README.md`, `docs/`, this file), commit messages, PR descriptions | English |
| Code comments (Java, TypeScript, SQL, YAML) | Portuguese |
| User-facing text in the UI and API error messages shown to users | Portuguese (Angola, `pt-AO`) |

## Stack

| Layer | Technology |
| --- | --- |
| Backend | Java 17, Spring Boot 3.x, Maven, modular monolith |
| Persistence | PostgreSQL 16, Spring Data JPA (`jakarta.persistence`), Flyway migrations |
| Auth | Keycloak (realm `barbershop`), backend as OAuth2 Resource Server (JWT) |
| Files | MinIO (S3 API) for expense receipts and visit payment receipts (`shared/storage`) |
| Tests | JUnit 5, AssertJ, Testcontainers (PostgreSQL) |
| Environment | Docker Compose (`docker-compose.yml` at the root); production on a VPS with Dokploy, with Keycloak and MinIO as shared services in the Dokploy Infra project (`infra-keycloak`, `infra-minio`) |

## Repository layout

```
/
├── CLAUDE.md
├── pom.xml, mvnw, Dockerfile
├── docker-compose.yml      # + docker-compose.prod.yml (Dokploy), docker-compose.dev-remote.yml
├── docs/MVP-PLAN.md
├── infra/                  # keycloak/realm-barbershop.json, backup/pg-backup.sh
├── src/main/java/ao/barbershop/
│   ├── shared/             # tenant context, security, audit, errors, money utilities
│   ├── company/            # tenant, users, roles
│   ├── partners/
│   ├── professionals/
│   ├── catalog/            # services offered and prices
│   ├── visits/             # service visits (a customer served by a professional)
│   ├── expenses/           # expenses, categories, envelopes, recurring expenses
│   ├── closing/            # split rules, advances, monthly closing
│   ├── loans/              # loans that top up the cash, and their repayments
│   ├── cashregister/       # daily cash register: opening, closing, day report
│   └── reports/
└── scripts/                # tests and dev stack on the VPS Docker
```

Each module has `api` (controllers + DTOs), `domain` (entities + rules) and `infra` (repositories) packages.
A module calls another only through that module's public service, never through its repositories.

## Core business rules

- **Split of the month's gross revenue** (visits with status `COMPLETED`), configurable per tenant, stored in
  `split_rule` with `valid_from`. The rules in force must add up to exactly 100%. Initial values:
  - `PROFESSIONALS` 40% — each professional gets 40% of the value of the services they performed.
  - `PARTNER` A 20%, `PARTNER` B 20% — of total revenue, regardless of who served the customer.
  - `EXPENSES` 15% — credited to the expenses envelope.
  - `RENT` 5% — credited to the rent envelope.
- **Own rate per professional** (contract): a `PROFESSIONALS` rule with `professional_id` overrides the base rate
  for that professional (higher or lower). It is outside the 100% and needs the base rule in the same set. What the
  professional gets above the base comes out of the partners' share, and what they get below goes to the partners,
  in proportion to their percentages: the partners' base becomes revenue − difference ÷ (sum of the partners'
  percentages). Without partner rules the difference goes to the `EXPENSES` envelope.
- **Monthly salary per professional** (contract): a `SALARIES` rule with `professional_id` and `amount` (no
  percentage), outside the 100%; it needs the base rule and excludes an own rate for the same professional. A salaried
  professional gets no commission: the base rate over what all of them billed becomes a single `SALARIES` share of the
  split, credited to the `SALARIES` envelope. The month's salaries are debited from that envelope by the closing and
  paid per person (salary − advances). A surplus carries over; a shortfall leaves the envelope negative with an alert,
  and the salary is still due. Salaries are due in full even without visits (no pro rata; the rules in force on the
  1st count). The `SALARIES` envelope never pays expenses nor receives loans.
- **Envelopes** (`EXPENSES`, `RENT`, `SALARIES`): accounts with a balance. The closing of an open month is recalculated
  automatically on every visit change, so the envelopes are credited as visits come in; each paid expense debits
  the envelope set on the expense. An expense can never take more than the envelope's available balance (the
  lowest month-end balance from the expense's month to the current month). A positive balance carries over. A
  balance that still turns negative (e.g. a visit voided after the money was spent) carries over as negative and
  raises an alert (it is not deducted from the partners unless decided otherwise). Recurring expenses without
  enough balance are skipped and retried by the daily job.
- **A partner who also works as a professional** gets both lines: the professional share and the partner share.
- **Advances** taken by partners and professionals are deducted at closing.
- **Loans** top up the cash: the lender is a partner or a third party (free-text name), never both. The loan is an
  `IN` movement in the envelope chosen on the loan (`EXPENSES` by default), so it can unblock expenses. Each
  repayment is an `OUT` movement from that envelope, limited to the envelope's available balance and to the amount
  still owed; the loan is `OUTSTANDING` until fully repaid, then `REPAID`. Loans do not enter the closing (a
  partner's loan is not added to or deducted from their share). A loan can be deleted only without repayments and
  while its money is still in the envelope. The cash report adds loans and subtracts repayments.
- **Monthly closing**: statuses `OPEN` → `PENDING_APPROVAL` → `CLOSED`. It can be recalculated while not `CLOSED`
  without duplicating lines. On close: store `rules_snapshot` (JSONB), lock the period's records; later
  corrections go in as adjustments in the next month.
- **Daily cash register**: each day has at most one register, opened with a change float and closed with the
  cash counted. Expected cash = float + `CASH` visits (`COMPLETED`) − cash expenses − cash advances + cash loans −
  cash repayments (`in_cash` on each record). A difference between counted and expected needs notes. A `CLOSED` day
  is locked like a closed month (visits, expenses, advances, loans and repayments dated that day), except generated
  recurring expenses, which are never cash. `PARTNER`, `MANAGER` and `CASHIER` open and close; only `PARTNER` and
  `MANAGER` reopen, with a reason. A void counts on the day it is made (`voided_at`), so that day must be open too.
  Recording visits does not require an open register.
- **Rounding**: `BigDecimal`, scale 2, `RoundingMode.HALF_EVEN`. The rounding difference goes to the `EXPENSES`
  envelope so the lines always add up to the revenue.
- Example that must pass in tests: revenue 1,500,000.00 → professionals 600,000.00; partner A 300,000.00;
  partner B 300,000.00; expenses 225,000.00; rent 75,000.00. A barber who billed 500,000.00 → 200,000.00.
  If that barber has a salary of 150,000.00 instead: professionals 400,000.00; salaries 200,000.00; the barber gets
  150,000.00 and 50,000.00 stays in the `SALARIES` envelope; the other shares do not change.

## Mandatory conventions

- **Multi-tenancy**: every business table has `tenant_id`. The tenant ALWAYS comes from the JWT `tenant_id` claim
  (`TenantContext`), never from a request parameter or body. A Hibernate filter is enabled per request.
  Each module has at least one test proving a tenant cannot read another tenant's data.
- **Money**: `NUMERIC(14,2)` in the database, `BigDecimal` in Java, decimal `string` in JSON. Never `double`.
  Currency is Kwanza (AOA).
- **Roles** (Keycloak realm roles): `PARTNER`, `MANAGER`, `CASHIER`, `PROFESSIONAL`. Protect endpoints with
  `@PreAuthorize`. `PROFESSIONAL` only sees their own visits and amounts.
- **Migrations**: Flyway only (`V<n>__description.sql`); `spring.jpa.hibernate.ddl-auto=validate`. Never edit an
  applied migration; add a new one.
- **API**: REST under `/api/v1/...`, DTOs as records separate from entities, Bean Validation, errors as
  RFC 7807 `ProblemDetail`.
- **Audit**: create, update and delete of visits, expenses, split rules and closings write to `audit_log`.
- **Naming**: tables and columns in snake_case (`visit_item`), classes in PascalCase.

## Data model (MVP)

| Table | Main columns |
| --- | --- |
| `tenant` | id, name, tax_id, phone, plan, status, business_type (`BARBERSHOP`/`BEAUTY_SALON`, UI look only), created_at |
| `app_user` | id, tenant_id, auth_id, name, phone, email, active |
| `user_role` | user_id, role |
| `partner` | id, tenant_id, user_id, active |
| `professional` | id, tenant_id, user_id, specialty, pay_type, active |
| `service` | id, tenant_id, name, category, price, duration_min, active |
| `customer` | id, tenant_id, name, phone |
| `visit` | id, tenant_id, professional_id, customer_id, visited_at, total, payment_method, status, void_reason, voided_at, voided_by, receipt_key, created_by |
| `visit_item` | id, visit_id, service_id, price |
| `expense_category` | id, tenant_id, name, type (`FIXED`/`VARIABLE`), default_envelope |
| `expense` | id, tenant_id, category_id, description, amount, expense_date, envelope, in_cash, receipt_key, recurring_expense_id, created_by |
| `recurring_expense` | id, tenant_id, category_id, description, amount, day_of_month, envelope, active |
| `envelope_movement` | id, tenant_id, envelope, type (`IN`/`OUT`), amount, movement_date, reference_type, reference_id |
| `advance` | id, tenant_id, partner_id, professional_id, amount, advance_date, description, in_cash |
| `loan` | id, tenant_id, partner_id, lender_name, amount, loan_date, envelope, description, in_cash, created_by |
| `loan_repayment` | id, tenant_id, loan_id, amount, repayment_date, description, in_cash, created_by |
| `cash_session` | id, tenant_id, business_date, status, opening_float, opened_by, opened_at, counted_cash, expected_cash, difference, closing_notes, closed_by, closed_at |
| `split_rule` | id, tenant_id, destination, partner_id, professional_id, percentage, amount (only `SALARIES`), valid_from, valid_to |
| `monthly_closing` | id, tenant_id, period (`YYYY-MM`), revenue, status, rules_snapshot, closed_at |
| `closing_approval` | closing_id, partner_id, approved_at |
| `closing_line` | id, closing_id, destination, partner_id, professional_id, base_amount, percentage, gross_amount, advances, net_amount, paid_at (`SALARIES` with `professional_id` = that person's salary, not part of the revenue split) |
| `audit_log` | id, tenant_id, user_id, entity, entity_id, action, before, after, created_at |

## Commands

```bash
docker compose up -d postgres keycloak minio   # infrastructure only (local dev)
docker compose up -d --build             # whole stack: + api, daily backup
./mvnw spring-boot:run                   # API at http://localhost:8080
./mvnw verify                            # tests (Docker required for Testcontainers)
.\scripts\verify-remote.ps1              # same tests on the VPS Docker (no local Docker); extra Maven args allowed
.\scripts\dev-remote.ps1 [-Api]          # dev infra (+ API) on the VPS Docker, SSH tunnel to the same localhost ports
.\scripts\dev-remote.ps1 -Down           # stop the VPS dev stack
```

## How to work

1. Before starting a phase, read it in `docs/MVP-PLAN.md` and state in a few lines what you will do.
2. Work in small steps. One commit per completed task, message in English, imperative mood.
3. A task is done only when `./mvnw verify` passes and the task's acceptance criteria are met. Tick the box in the plan.
4. Do not change the business rules in this file on your own. If a rule is ambiguous, use the default in
   "Open decisions" in the plan and record the assumption at the end of the phase.
5. Do not add dependencies outside the stack without explaining why.
6. At the end of each phase, summarise: what was done, how to test it manually, assumptions, what is pending.
