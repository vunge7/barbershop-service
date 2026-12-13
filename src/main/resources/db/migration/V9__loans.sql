-- Empréstimos para reforço do caixa: o dinheiro entra num envelope e sai dele em cada reembolso.
-- O credor é um sócio registado ou um terceiro (nome livre), nunca os dois.
CREATE TABLE loan (
    id          UUID PRIMARY KEY,
    tenant_id   UUID           NOT NULL REFERENCES tenant (id),
    partner_id  UUID REFERENCES partner (id),
    lender_name VARCHAR(120),
    amount      NUMERIC(14, 2) NOT NULL CHECK (amount > 0),
    loan_date   DATE           NOT NULL,
    envelope    VARCHAR(20)    NOT NULL CHECK (envelope IN ('EXPENSES', 'RENT')),
    description VARCHAR(200),
    created_by  UUID REFERENCES app_user (id),
    created_at  TIMESTAMPTZ    NOT NULL DEFAULT now(),
    version     INTEGER        NOT NULL DEFAULT 0,
    CONSTRAINT ck_loan_lender CHECK ((partner_id IS NULL) <> (lender_name IS NULL))
);

CREATE INDEX idx_loan_tenant_date ON loan (tenant_id, loan_date);

-- Reembolsos de um empréstimo; cada um debita o envelope do empréstimo
CREATE TABLE loan_repayment (
    id             UUID PRIMARY KEY,
    tenant_id      UUID           NOT NULL REFERENCES tenant (id),
    loan_id        UUID           NOT NULL REFERENCES loan (id),
    amount         NUMERIC(14, 2) NOT NULL CHECK (amount > 0),
    repayment_date DATE           NOT NULL,
    description    VARCHAR(200),
    created_by     UUID REFERENCES app_user (id),
    created_at     TIMESTAMPTZ    NOT NULL DEFAULT now()
);

CREATE INDEX idx_loan_repayment_loan ON loan_repayment (loan_id);
CREATE INDEX idx_loan_repayment_tenant_date ON loan_repayment (tenant_id, repayment_date);

-- Os movimentos dos envelopes passam a ter origem também em empréstimos e reembolsos
ALTER TABLE envelope_movement DROP CONSTRAINT envelope_movement_reference_type_check;
ALTER TABLE envelope_movement ADD CONSTRAINT envelope_movement_reference_type_check
    CHECK (reference_type IN ('EXPENSE', 'CLOSING', 'ADJUSTMENT', 'LOAN', 'LOAN_REPAYMENT'));
