-- Caixa diário: abre com um fundo de troco e fecha com a contagem do numerário.
-- Um dia fechado fica bloqueado (atendimentos, despesas, adiantamentos, empréstimos e reembolsos desse dia).
CREATE TABLE cash_session (
    id            UUID PRIMARY KEY,
    tenant_id     UUID           NOT NULL REFERENCES tenant (id),
    business_date DATE           NOT NULL,
    status        VARCHAR(20)    NOT NULL CHECK (status IN ('OPEN', 'CLOSED')),
    opening_float NUMERIC(14, 2) NOT NULL CHECK (opening_float >= 0),
    opened_by     UUID REFERENCES app_user (id),
    opened_at     TIMESTAMPTZ    NOT NULL,
    counted_cash  NUMERIC(14, 2) CHECK (counted_cash >= 0),
    expected_cash NUMERIC(14, 2),
    difference    NUMERIC(14, 2),
    closing_notes VARCHAR(500),
    closed_by     UUID REFERENCES app_user (id),
    closed_at     TIMESTAMPTZ,
    version       INTEGER        NOT NULL DEFAULT 0,
    CONSTRAINT uq_cash_session_date UNIQUE (tenant_id, business_date),
    CONSTRAINT ck_cash_session_closed CHECK (status = 'OPEN'
        OR (counted_cash IS NOT NULL AND expected_cash IS NOT NULL AND difference IS NOT NULL AND closed_at IS NOT NULL))
);

-- Que movimentos passaram pela gaveta (numerário); os antigos ficam como não numerário
ALTER TABLE expense ADD COLUMN in_cash BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE advance ADD COLUMN in_cash BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE loan ADD COLUMN in_cash BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE loan_repayment ADD COLUMN in_cash BOOLEAN NOT NULL DEFAULT FALSE;

-- Quando e por quem o atendimento foi anulado; as anulações aparecem no caixa do dia em que foram feitas
ALTER TABLE visit
    ADD COLUMN voided_at TIMESTAMPTZ,
    ADD COLUMN voided_by UUID REFERENCES app_user (id);

-- As anulações anteriores só estavam registadas na auditoria
UPDATE visit v
SET voided_at = a.created_at,
    voided_by = a.user_id
FROM (SELECT DISTINCT ON (entity_id) entity_id, created_at, user_id
      FROM audit_log
      WHERE entity = 'Visit' AND action = 'VOID'
      ORDER BY entity_id, created_at DESC) a
WHERE v.id = a.entity_id
  AND v.status = 'VOIDED';

-- Anulações sem registo na auditoria: usa a data do atendimento
UPDATE visit SET voided_at = visited_at WHERE status = 'VOIDED' AND voided_at IS NULL;

CREATE INDEX idx_visit_tenant_voided ON visit (tenant_id, voided_at) WHERE voided_at IS NOT NULL;
