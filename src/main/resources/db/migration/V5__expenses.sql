-- Despesas recorrentes (ex.: renda): geram uma despesa por mês, no dia indicado
CREATE TABLE recurring_expense (
    id           UUID PRIMARY KEY,
    tenant_id    UUID           NOT NULL REFERENCES tenant (id),
    category_id  UUID           NOT NULL REFERENCES expense_category (id),
    description  VARCHAR(200)   NOT NULL,
    amount       NUMERIC(14, 2) NOT NULL CHECK (amount > 0),
    day_of_month INTEGER        NOT NULL CHECK (day_of_month BETWEEN 1 AND 31),
    envelope     VARCHAR(20)    NOT NULL CHECK (envelope IN ('EXPENSES', 'RENT')),
    active       BOOLEAN        NOT NULL DEFAULT TRUE
);

-- Despesas pagas; cada uma debita o envelope indicado
CREATE TABLE expense (
    id                   UUID PRIMARY KEY,
    tenant_id            UUID           NOT NULL REFERENCES tenant (id),
    category_id          UUID           NOT NULL REFERENCES expense_category (id),
    description          VARCHAR(200)   NOT NULL,
    amount               NUMERIC(14, 2) NOT NULL CHECK (amount > 0),
    expense_date         DATE           NOT NULL,
    envelope             VARCHAR(20)    NOT NULL CHECK (envelope IN ('EXPENSES', 'RENT')),
    receipt_key          VARCHAR(400),
    recurring_expense_id UUID REFERENCES recurring_expense (id),
    created_by           UUID REFERENCES app_user (id),
    created_at           TIMESTAMPTZ    NOT NULL DEFAULT now(),
    version              INTEGER        NOT NULL DEFAULT 0
);

CREATE INDEX idx_expense_tenant_date ON expense (tenant_id, expense_date);

-- Garante a idempotência da geração mensal: uma despesa por recorrência e por mês
CREATE UNIQUE INDEX uq_expense_recurring_month
    ON expense (recurring_expense_id, (date_trunc('month', expense_date::timestamp)))
    WHERE recurring_expense_id IS NOT NULL;

-- Movimentos dos envelopes: entradas (fecho do mês) e saídas (despesas pagas)
CREATE TABLE envelope_movement (
    id             UUID PRIMARY KEY,
    tenant_id      UUID           NOT NULL REFERENCES tenant (id),
    envelope       VARCHAR(20)    NOT NULL CHECK (envelope IN ('EXPENSES', 'RENT')),
    type           VARCHAR(10)    NOT NULL CHECK (type IN ('IN', 'OUT')),
    amount         NUMERIC(14, 2) NOT NULL CHECK (amount >= 0),
    movement_date  DATE           NOT NULL,
    reference_type VARCHAR(20)    NOT NULL CHECK (reference_type IN ('EXPENSE', 'CLOSING', 'ADJUSTMENT')),
    reference_id   UUID           NOT NULL
);

CREATE INDEX idx_envelope_movement_tenant ON envelope_movement (tenant_id, envelope, movement_date);
CREATE UNIQUE INDEX uq_envelope_movement_reference ON envelope_movement (reference_type, reference_id, envelope);
