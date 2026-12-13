-- Adiantamentos a sócios ou profissionais, descontados no fecho do mês
CREATE TABLE advance (
    id              UUID PRIMARY KEY,
    tenant_id       UUID           NOT NULL REFERENCES tenant (id),
    partner_id      UUID REFERENCES partner (id),
    professional_id UUID REFERENCES professional (id),
    amount          NUMERIC(14, 2) NOT NULL CHECK (amount > 0),
    advance_date    DATE           NOT NULL,
    description     VARCHAR(200),
    created_by      UUID REFERENCES app_user (id),
    CONSTRAINT ck_advance_person CHECK ((partner_id IS NULL) <> (professional_id IS NULL))
);

CREATE INDEX idx_advance_tenant_date ON advance (tenant_id, advance_date);

-- Fecho mensal: OPEN -> PENDING_APPROVAL -> CLOSED
CREATE TABLE monthly_closing (
    id             UUID PRIMARY KEY,
    tenant_id      UUID           NOT NULL REFERENCES tenant (id),
    period         VARCHAR(7)     NOT NULL CHECK (period ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'),
    revenue        NUMERIC(14, 2) NOT NULL DEFAULT 0,
    status         VARCHAR(20)    NOT NULL CHECK (status IN ('OPEN', 'PENDING_APPROVAL', 'CLOSED')),
    rules_snapshot JSONB,
    calculated_at  TIMESTAMPTZ,
    submitted_at   TIMESTAMPTZ,
    closed_at      TIMESTAMPTZ,
    version        INTEGER        NOT NULL DEFAULT 0,
    CONSTRAINT uq_monthly_closing_period UNIQUE (tenant_id, period)
);

-- Aprovação de cada sócio
CREATE TABLE closing_approval (
    closing_id  UUID        NOT NULL REFERENCES monthly_closing (id) ON DELETE CASCADE,
    partner_id  UUID        NOT NULL REFERENCES partner (id),
    approved_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (closing_id, partner_id)
);

-- Linhas do fecho: quanto cabe a cada destino/pessoa
CREATE TABLE closing_line (
    id              UUID PRIMARY KEY,
    closing_id      UUID           NOT NULL REFERENCES monthly_closing (id) ON DELETE CASCADE,
    destination     VARCHAR(20)    NOT NULL CHECK (destination IN ('PROFESSIONALS', 'PARTNER', 'EXPENSES', 'RENT')),
    partner_id      UUID REFERENCES partner (id),
    professional_id UUID REFERENCES professional (id),
    base_amount     NUMERIC(14, 2) NOT NULL,
    percentage      NUMERIC(5, 2)  NOT NULL,
    gross_amount    NUMERIC(14, 2) NOT NULL,
    advances        NUMERIC(14, 2) NOT NULL DEFAULT 0,
    net_amount      NUMERIC(14, 2) NOT NULL,
    paid_at         TIMESTAMPTZ
);

CREATE INDEX idx_closing_line_closing ON closing_line (closing_id);
