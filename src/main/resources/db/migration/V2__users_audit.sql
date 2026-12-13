-- Utilizadores da aplicação (ligados ao Keycloak pelo auth_id = claim "sub")
CREATE TABLE app_user (
    id        UUID PRIMARY KEY,
    tenant_id UUID         NOT NULL REFERENCES tenant (id),
    auth_id   VARCHAR(100) NOT NULL,
    name      VARCHAR(150) NOT NULL,
    phone     VARCHAR(30),
    email     VARCHAR(150),
    active    BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT uq_app_user_auth UNIQUE (tenant_id, auth_id)
);

-- Papéis de cada utilizador (cópia dos papéis do realm Keycloak)
CREATE TABLE user_role (
    user_id UUID        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    role    VARCHAR(20) NOT NULL CHECK (role IN ('PARTNER', 'MANAGER', 'CASHIER', 'PROFESSIONAL')),
    PRIMARY KEY (user_id, role)
);

-- Auditoria: quem criou, alterou ou apagou o quê (estado antes e depois em JSON)
CREATE TABLE audit_log (
    id         UUID PRIMARY KEY,
    tenant_id  UUID        NOT NULL REFERENCES tenant (id),
    user_id    UUID REFERENCES app_user (id),
    entity     VARCHAR(60) NOT NULL,
    entity_id  UUID        NOT NULL,
    action     VARCHAR(20) NOT NULL,
    before     JSONB,
    after      JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_audit_log_entity ON audit_log (tenant_id, entity, entity_id);
