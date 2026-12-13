-- Percentagem própria de um profissional (contrato): excepção à percentagem base dos profissionais.
-- Não entra na soma dos 100%; a diferença face à base sai (ou volta) para os sócios.
ALTER TABLE split_rule ADD COLUMN professional_id UUID REFERENCES professional (id);

ALTER TABLE split_rule ADD CONSTRAINT ck_split_rule_professional
    CHECK (professional_id IS NULL OR destination = 'PROFESSIONALS');
