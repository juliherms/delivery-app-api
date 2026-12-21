-- Fatia 4: PIX e cartão simulados. Nunca guardamos número completo do cartão nem CVV.
ALTER TABLE pagamento
    ADD COLUMN codigo            UUID,
    ADD COLUMN codigo_pix        VARCHAR(255),
    ADD COLUMN expira_em         TIMESTAMPTZ,
    ADD COLUMN ultimos4_digitos VARCHAR(4),
    ADD COLUMN bandeira          VARCHAR(12),
    ADD COLUMN transacao_id      VARCHAR(40),
    ADD COLUMN criado_em         TIMESTAMPTZ NOT NULL DEFAULT now();

UPDATE pagamento SET codigo = gen_random_uuid() WHERE codigo IS NULL;

ALTER TABLE pagamento
    ALTER COLUMN codigo SET NOT NULL,
    ADD CONSTRAINT uk_pagamento_codigo UNIQUE (codigo);

CREATE INDEX idx_pagamento_forma_status ON pagamento (forma, status);
