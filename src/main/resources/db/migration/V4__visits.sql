-- Clientes (opcionais num atendimento)
CREATE TABLE customer (
    id        UUID PRIMARY KEY,
    tenant_id UUID         NOT NULL REFERENCES tenant (id),
    name      VARCHAR(150) NOT NULL,
    phone     VARCHAR(30)
);

CREATE INDEX idx_customer_tenant_name ON customer (tenant_id, lower(name));
CREATE UNIQUE INDEX uq_customer_phone ON customer (tenant_id, phone) WHERE phone IS NOT NULL;

-- Atendimentos: um cliente atendido por um profissional. Nunca são apagados, só anulados.
CREATE TABLE visit (
    id              UUID PRIMARY KEY,
    tenant_id       UUID           NOT NULL REFERENCES tenant (id),
    professional_id UUID           NOT NULL REFERENCES professional (id),
    customer_id     UUID REFERENCES customer (id),
    visited_at      TIMESTAMPTZ    NOT NULL,
    total           NUMERIC(14, 2) NOT NULL CHECK (total >= 0),
    payment_method  VARCHAR(30)    NOT NULL
        CHECK (payment_method IN ('CASH', 'CARD', 'BANK_TRANSFER', 'MULTICAIXA_EXPRESS')),
    status          VARCHAR(20)    NOT NULL CHECK (status IN ('COMPLETED', 'VOIDED')),
    void_reason     VARCHAR(300),
    created_by      UUID REFERENCES app_user (id),
    created_at      TIMESTAMPTZ    NOT NULL DEFAULT now(),
    version         INTEGER        NOT NULL DEFAULT 0,
    CONSTRAINT ck_visit_void_reason CHECK (status <> 'VOIDED' OR void_reason IS NOT NULL)
);

CREATE INDEX idx_visit_tenant_date ON visit (tenant_id, visited_at);
CREATE INDEX idx_visit_professional ON visit (tenant_id, professional_id, visited_at);

-- Serviços prestados num atendimento, com o preço copiado do catálogo no momento
CREATE TABLE visit_item (
    id         UUID PRIMARY KEY,
    visit_id   UUID           NOT NULL REFERENCES visit (id) ON DELETE CASCADE,
    service_id UUID           NOT NULL REFERENCES service (id),
    price      NUMERIC(14, 2) NOT NULL CHECK (price >= 0)
);

CREATE INDEX idx_visit_item_visit ON visit_item (visit_id);
