-- Foto do comprovativo do pagamento do atendimento (Multicaixa, cartão, transferência), guardada no MinIO.
-- A aplicação web exige-a nos pagamentos que não são em numerário; os atendimentos antigos ficam sem foto.
ALTER TABLE visit
    ADD COLUMN receipt_key VARCHAR(400);
