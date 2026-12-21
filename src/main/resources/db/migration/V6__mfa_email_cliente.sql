-- Fatia 7: verificação do e-mail e MFA por e-mail do cliente.
-- Usuários que já existem ficam como verificados (ninguém é bloqueado); os novos nascem não verificados.
ALTER TABLE usuario ADD COLUMN email_verificado BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE usuario ALTER COLUMN email_verificado SET DEFAULT FALSE;

CREATE TABLE desafio_mfa (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo          UUID        NOT NULL UNIQUE,
    usuario_id      BIGINT      NOT NULL REFERENCES usuario (id),
    codigo_hash     VARCHAR(64) NOT NULL,
    criado_em       TIMESTAMPTZ NOT NULL,
    expira_em       TIMESTAMPTZ NOT NULL,
    ultimo_envio_em TIMESTAMPTZ NOT NULL,
    tentativas      INTEGER     NOT NULL DEFAULT 0,
    version         BIGINT      NOT NULL DEFAULT 0
);

CREATE INDEX ix_desafio_mfa_usuario ON desafio_mfa (usuario_id);
