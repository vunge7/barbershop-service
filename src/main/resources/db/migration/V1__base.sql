-- Tenants: cada barbearia/salão cliente do SaaS
CREATE TABLE tenant (
    id         UUID PRIMARY KEY,
    name       VARCHAR(150) NOT NULL,
    tax_id     VARCHAR(30),
    phone      VARCHAR(30),
    plan       VARCHAR(30)  NOT NULL DEFAULT 'MVP',
    status     VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
