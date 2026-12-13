-- Momento da última alteração feita na aplicação (por um sócio ou gerente). Tokens emitidos antes disso
-- trazem dados antigos e não podem sobrescrever o nome, o email e os papéis até expirarem.
ALTER TABLE app_user ADD COLUMN profile_updated_at TIMESTAMPTZ;
