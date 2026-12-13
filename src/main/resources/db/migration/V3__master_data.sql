-- Sócios: cada sócio é um utilizador da aplicação
CREATE TABLE partner (
    id        UUID PRIMARY KEY,
    tenant_id UUID    NOT NULL REFERENCES tenant (id),
    user_id   UUID    NOT NULL REFERENCES app_user (id),
    active    BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT uq_partner_user UNIQUE (tenant_id, user_id)
);

-- Profissionais (barbeiros, cabeleireiras, ...). O utilizador é opcional, por isso guardamos o nome.
CREATE TABLE professional (
    id        UUID PRIMARY KEY,
    tenant_id UUID         NOT NULL REFERENCES tenant (id),
    user_id   UUID REFERENCES app_user (id),
    name      VARCHAR(150) NOT NULL,
    specialty VARCHAR(100),
    pay_type  VARCHAR(20)  NOT NULL DEFAULT 'COMMISSION' CHECK (pay_type IN ('COMMISSION')),
    active    BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT uq_professional_user UNIQUE (tenant_id, user_id)
);

-- Serviços oferecidos e respectivos preços
CREATE TABLE service (
    id           UUID PRIMARY KEY,
    tenant_id    UUID           NOT NULL REFERENCES tenant (id),
    name         VARCHAR(120)   NOT NULL,
    category     VARCHAR(60),
    price        NUMERIC(14, 2) NOT NULL CHECK (price >= 0),
    duration_min INTEGER CHECK (duration_min > 0),
    active       BOOLEAN        NOT NULL DEFAULT TRUE
);

CREATE INDEX idx_service_tenant ON service (tenant_id, name);

-- Categorias de despesa e o envelope que pagam por omissão
CREATE TABLE expense_category (
    id               UUID PRIMARY KEY,
    tenant_id        UUID         NOT NULL REFERENCES tenant (id),
    name             VARCHAR(100) NOT NULL,
    type             VARCHAR(20)  NOT NULL CHECK (type IN ('FIXED', 'VARIABLE')),
    default_envelope VARCHAR(20)  NOT NULL CHECK (default_envelope IN ('EXPENSES', 'RENT')),
    CONSTRAINT uq_expense_category_name UNIQUE (tenant_id, name)
);

-- Regras de divisão da receita do mês, com vigência (valid_from .. valid_to)
CREATE TABLE split_rule (
    id          UUID PRIMARY KEY,
    tenant_id   UUID          NOT NULL REFERENCES tenant (id),
    destination VARCHAR(20)   NOT NULL CHECK (destination IN ('PROFESSIONALS', 'PARTNER', 'EXPENSES', 'RENT')),
    partner_id  UUID REFERENCES partner (id),
    percentage  NUMERIC(5, 2) NOT NULL CHECK (percentage > 0 AND percentage <= 100),
    valid_from  DATE          NOT NULL,
    valid_to    DATE,
    CONSTRAINT ck_split_rule_partner CHECK ((destination = 'PARTNER') = (partner_id IS NOT NULL)),
    CONSTRAINT ck_split_rule_validity CHECK (valid_to IS NULL OR valid_to >= valid_from)
);

CREATE INDEX idx_split_rule_tenant ON split_rule (tenant_id, valid_from);
