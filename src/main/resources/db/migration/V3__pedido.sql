CREATE TABLE pedido (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo              UUID          NOT NULL UNIQUE,
    version             BIGINT        NOT NULL DEFAULT 0,
    cliente_id          BIGINT        NOT NULL REFERENCES cliente (id),
    restaurante_id      BIGINT        NOT NULL REFERENCES restaurante (id),
    entregador_id       BIGINT        REFERENCES entregador (id),
    endereco_entrega_id BIGINT        NOT NULL REFERENCES endereco (id),
    forma_pagamento     VARCHAR(20)   NOT NULL,
    status              VARCHAR(25)   NOT NULL,
    subtotal            NUMERIC(10,2) NOT NULL,
    taxa_entrega        NUMERIC(10,2) NOT NULL,
    total               NUMERIC(10,2) NOT NULL,
    criado_em           TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_pedido_forma CHECK (forma_pagamento IN ('DINHEIRO', 'PIX', 'CARTAO_CREDITO')),
    CONSTRAINT ck_pedido_status CHECK (status IN ('AGUARDANDO_PAGAMENTO', 'CONFIRMADO', 'EM_PREPARO',
        'PRONTO_PARA_RETIRADA', 'ENTREGADOR_ATRIBUIDO', 'SAIU_PARA_ENTREGA', 'ENTREGUE', 'CANCELADO')),
    CONSTRAINT ck_pedido_valores CHECK (subtotal >= 0 AND taxa_entrega >= 0 AND total >= 0)
);
CREATE INDEX ix_pedido_status ON pedido (status);
CREATE INDEX ix_pedido_cliente ON pedido (cliente_id, criado_em DESC);
CREATE INDEX ix_pedido_restaurante ON pedido (restaurante_id, criado_em DESC);
CREATE INDEX ix_pedido_entregador ON pedido (entregador_id);
CREATE INDEX ix_pedido_endereco ON pedido (endereco_entrega_id);

CREATE TABLE item_pedido (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    pedido_id      BIGINT        NOT NULL REFERENCES pedido (id),
    -- Anulável: apagar um produto já vendido não quebra o histórico (o item guarda nome e preço).
    produto_id     BIGINT        REFERENCES produto (id) ON DELETE SET NULL,
    nome_produto   VARCHAR(120)  NOT NULL,
    preco_unitario NUMERIC(10,2) NOT NULL,
    quantidade     INTEGER       NOT NULL,
    observacao     VARCHAR(200),
    subtotal       NUMERIC(10,2) NOT NULL,
    CONSTRAINT ck_item_quantidade CHECK (quantidade BETWEEN 1 AND 20)
);
CREATE INDEX ix_item_pedido_pedido ON item_pedido (pedido_id);
CREATE INDEX ix_item_pedido_produto ON item_pedido (produto_id);

CREATE TABLE pagamento (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    version     BIGINT        NOT NULL DEFAULT 0,
    pedido_id   BIGINT        NOT NULL REFERENCES pedido (id),
    forma       VARCHAR(20)   NOT NULL,
    status      VARCHAR(20)   NOT NULL,
    valor       NUMERIC(10,2) NOT NULL,
    troco_para  NUMERIC(10,2),
    CONSTRAINT uk_pagamento_pedido UNIQUE (pedido_id),
    CONSTRAINT ck_pagamento_forma CHECK (forma IN ('DINHEIRO', 'PIX', 'CARTAO_CREDITO')),
    CONSTRAINT ck_pagamento_status CHECK (status IN ('PENDENTE', 'APROVADO', 'RECUSADO', 'EXPIRADO',
        'ESTORNADO', 'PAGO', 'CANCELADO'))
);

CREATE TABLE historico_status_pedido (
    id                      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    pedido_id               BIGINT       NOT NULL REFERENCES pedido (id),
    status_anterior         VARCHAR(25),
    status_novo             VARCHAR(25)  NOT NULL,
    alterado_por            VARCHAR(15)  NOT NULL,
    alterado_por_usuario_id BIGINT,
    motivo                  VARCHAR(300),
    alterado_em             TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_historico_pedido ON historico_status_pedido (pedido_id, id);
