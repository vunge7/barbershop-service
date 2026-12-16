-- Profissionais com salário mensal (contrato): regra SALARIES com o profissional e o valor, fora da soma dos 100%.
-- A percentagem base sobre o que eles facturam alimenta o envelope dos salários, que paga os salários do mês.
ALTER TABLE split_rule ADD COLUMN amount NUMERIC(14, 2) CHECK (amount > 0);
ALTER TABLE split_rule ALTER COLUMN percentage DROP NOT NULL;

ALTER TABLE split_rule DROP CONSTRAINT split_rule_destination_check;
ALTER TABLE split_rule ADD CONSTRAINT split_rule_destination_check
    CHECK (destination IN ('PROFESSIONALS', 'SALARIES', 'PARTNER', 'EXPENSES', 'RENT'));

ALTER TABLE split_rule DROP CONSTRAINT ck_split_rule_professional;
ALTER TABLE split_rule ADD CONSTRAINT ck_split_rule_professional
    CHECK (professional_id IS NULL OR destination IN ('PROFESSIONALS', 'SALARIES'));

-- Um salário tem valor e profissional; as outras regras têm percentagem
ALTER TABLE split_rule ADD CONSTRAINT ck_split_rule_salary CHECK (
    CASE WHEN destination = 'SALARIES'
         THEN amount IS NOT NULL AND professional_id IS NOT NULL AND percentage IS NULL
         ELSE amount IS NULL AND percentage IS NOT NULL END);

-- No fecho, SALARIES sem profissional é a parte da divisão; com profissional, é o salário dessa pessoa
ALTER TABLE closing_line DROP CONSTRAINT closing_line_destination_check;
ALTER TABLE closing_line ADD CONSTRAINT closing_line_destination_check
    CHECK (destination IN ('PROFESSIONALS', 'SALARIES', 'PARTNER', 'EXPENSES', 'RENT'));

-- Envelope dos salários: entra a parte da divisão (CLOSING) e saem os salários do mês (SALARY)
ALTER TABLE envelope_movement DROP CONSTRAINT envelope_movement_envelope_check;
ALTER TABLE envelope_movement ADD CONSTRAINT envelope_movement_envelope_check
    CHECK (envelope IN ('EXPENSES', 'RENT', 'SALARIES'));

ALTER TABLE envelope_movement DROP CONSTRAINT envelope_movement_reference_type_check;
ALTER TABLE envelope_movement ADD CONSTRAINT envelope_movement_reference_type_check
    CHECK (reference_type IN ('EXPENSE', 'CLOSING', 'SALARY', 'ADJUSTMENT', 'LOAN', 'LOAN_REPAYMENT'));
