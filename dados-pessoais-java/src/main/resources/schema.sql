CREATE TABLE IF NOT EXISTS conhecimento (
    id   BIGINT AUTO_INCREMENT PRIMARY KEY,
    nome VARCHAR(255) NOT NULL UNIQUE
);

CREATE TABLE IF NOT EXISTS pessoa (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    username         VARCHAR(255) NOT NULL UNIQUE,
    nome_completo    VARCHAR(255) NOT NULL,
    data_nascimento  DATE         NOT NULL,
    email            VARCHAR(255) NOT NULL UNIQUE,
    telefone         VARCHAR(50),
    senha            VARCHAR(255) NOT NULL
);

CREATE TABLE IF NOT EXISTS pessoa_conhecimento (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    pessoa_id        BIGINT NOT NULL,
    conhecimento_id  BIGINT NOT NULL
);
