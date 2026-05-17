-- ON CONFLICT DO NOTHING garante idempotência: seguro para ddl-auto=update
-- (dados persistem entre reinicializações) e ddl-auto=create (tabelas recriadas).
-- Suportado por PostgreSQL e H2 2.x.
INSERT INTO conhecimento (nome) VALUES ('Java')        ON CONFLICT (nome) DO NOTHING;
INSERT INTO conhecimento (nome) VALUES ('Kotlin')      ON CONFLICT (nome) DO NOTHING;
INSERT INTO conhecimento (nome) VALUES ('Spring Boot') ON CONFLICT (nome) DO NOTHING;
INSERT INTO conhecimento (nome) VALUES ('React')       ON CONFLICT (nome) DO NOTHING;
INSERT INTO conhecimento (nome) VALUES ('Angular')     ON CONFLICT (nome) DO NOTHING;
