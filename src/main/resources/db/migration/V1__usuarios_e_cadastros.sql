CREATE TABLE usuario (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo      UUID         NOT NULL UNIQUE,
    nome        VARCHAR(120) NOT NULL,
    email       VARCHAR(180) NOT NULL,
    senha_hash  VARCHAR(100) NOT NULL,
    perfil      VARCHAR(20)  NOT NULL,
    ativo       BOOLEAN      NOT NULL DEFAULT TRUE,
    criado_em   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uk_usuario_email UNIQUE (email),
    CONSTRAINT ck_usuario_perfil CHECK (perfil IN ('CLIENTE', 'RESTAURANTE', 'ENTREGADOR', 'ADMIN'))
);

CREATE TABLE endereco (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    logradouro  VARCHAR(150) NOT NULL,
    numero      VARCHAR(20)  NOT NULL,
    complemento VARCHAR(100),
    bairro      VARCHAR(100) NOT NULL,
    cidade      VARCHAR(100) NOT NULL,
    uf          VARCHAR(2)   NOT NULL,
    cep         VARCHAR(8)   NOT NULL
);

CREATE TABLE cliente (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo      UUID        NOT NULL UNIQUE,
    usuario_id  BIGINT      NOT NULL REFERENCES usuario (id),
    cpf         VARCHAR(11) NOT NULL,
    telefone    VARCHAR(20) NOT NULL,
    CONSTRAINT uk_cliente_usuario UNIQUE (usuario_id),
    CONSTRAINT uk_cliente_cpf UNIQUE (cpf)
);

CREATE TABLE cliente_endereco (
    cliente_id  BIGINT NOT NULL REFERENCES cliente (id),
    endereco_id BIGINT NOT NULL REFERENCES endereco (id),
    PRIMARY KEY (cliente_id, endereco_id)
);
CREATE INDEX ix_cliente_endereco_endereco ON cliente_endereco (endereco_id);

CREATE TABLE entregador (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo      UUID        NOT NULL UNIQUE,
    usuario_id  BIGINT      NOT NULL REFERENCES usuario (id),
    cpf         VARCHAR(11) NOT NULL,
    veiculo     VARCHAR(60) NOT NULL,
    status      VARCHAR(25) NOT NULL DEFAULT 'PENDENTE_APROVACAO',
    disponivel  BOOLEAN     NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_entregador_usuario UNIQUE (usuario_id),
    CONSTRAINT uk_entregador_cpf UNIQUE (cpf),
    CONSTRAINT ck_entregador_status CHECK (status IN ('PENDENTE_APROVACAO', 'ATIVO', 'BLOQUEADO'))
);

CREATE TABLE restaurante (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo        UUID          NOT NULL UNIQUE,
    usuario_id    BIGINT        NOT NULL REFERENCES usuario (id),
    nome          VARCHAR(120)  NOT NULL,
    cnpj          VARCHAR(14)   NOT NULL,
    endereco_id   BIGINT        NOT NULL REFERENCES endereco (id),
    taxa_entrega  NUMERIC(10,2) NOT NULL,
    status        VARCHAR(25)   NOT NULL DEFAULT 'PENDENTE_APROVACAO',
    aberto        BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_restaurante_usuario UNIQUE (usuario_id),
    CONSTRAINT uk_restaurante_cnpj UNIQUE (cnpj),
    CONSTRAINT ck_restaurante_status CHECK (status IN ('PENDENTE_APROVACAO', 'ATIVO', 'BLOQUEADO')),
    CONSTRAINT ck_restaurante_taxa CHECK (taxa_entrega >= 0)
);
CREATE INDEX ix_restaurante_endereco ON restaurante (endereco_id);
