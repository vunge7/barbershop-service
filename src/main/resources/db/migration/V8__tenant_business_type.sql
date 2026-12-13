-- Tipo de negócio da empresa: define a aparência da aplicação (barbearia ou salão de beleza).
-- As empresas existentes ficam como barbearia, que era a única aparência até aqui.
ALTER TABLE tenant
    ADD COLUMN business_type VARCHAR(20) NOT NULL DEFAULT 'BARBERSHOP'
        CHECK (business_type IN ('BARBERSHOP', 'BEAUTY_SALON'));
