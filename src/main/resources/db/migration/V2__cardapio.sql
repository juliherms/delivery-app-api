-- unaccent: busca de restaurantes sem diferenciar acentos (extensao "trusted" no PostgreSQL 13+).
CREATE EXTENSION IF NOT EXISTS unaccent;

CREATE TABLE categoria (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo          UUID         NOT NULL UNIQUE,
    restaurante_id  BIGINT       NOT NULL REFERENCES restaurante (id),
    nome            VARCHAR(100) NOT NULL,
    ordem_exibicao  INTEGER,
    CONSTRAINT ck_categoria_ordem CHECK (ordem_exibicao IS NULL OR ordem_exibicao >= 0)
);
CREATE UNIQUE INDEX uk_categoria_restaurante_nome ON categoria (restaurante_id, lower(nome));

CREATE TABLE produto (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo       UUID          NOT NULL UNIQUE,
    categoria_id BIGINT        NOT NULL REFERENCES categoria (id),
    nome         VARCHAR(120)  NOT NULL,
    descricao    VARCHAR(500),
    preco        NUMERIC(10,2) NOT NULL,
    disponivel   BOOLEAN       NOT NULL DEFAULT TRUE,
    CONSTRAINT ck_produto_preco CHECK (preco > 0)
);
CREATE UNIQUE INDEX uk_produto_categoria_nome ON produto (categoria_id, lower(nome));

CREATE INDEX ix_restaurante_status ON restaurante (status);
