package br.com.juliherms;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.UUID;
import javax.sql.DataSource;
import org.eclipse.microprofile.config.ConfigProvider;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

/** Fatia 7 (M14): usuários que já existiam antes da V6 ficam com o e-mail verificado; os novos, não. */
@io.quarkus.test.junit.QuarkusTest
class MigracaoMfaTest {

    @Inject
    DataSource dataSource;

    @Test
    void deveMarcarUsuariosExistentesComoVerificadosENovosComoNaoVerificados() throws Exception {
        String banco = "migracao_v6_" + UUID.randomUUID().toString().replace("-", "");
        String urlAdmin;
        try (Connection c = dataSource.getConnection(); var s = c.createStatement()) {
            urlAdmin = c.getMetaData().getURL();
            s.execute("CREATE DATABASE " + banco);
        }
        String url = urlAdmin.replaceFirst("/[^/?]+(\\?|$)", "/" + banco + "$1");
        var config = ConfigProvider.getConfig();
        String usuario = config.getValue("quarkus.datasource.username", String.class);
        String senha = config.getValue("quarkus.datasource.password", String.class);

        try {
            migrar(url, usuario, senha, "5");
            try (Connection c = DriverManager.getConnection(url, usuario, senha); var s = c.createStatement()) {
                s.execute("INSERT INTO usuario (codigo, nome, email, senha_hash, perfil) VALUES "
                        + "(gen_random_uuid(), 'Antiga', 'antiga@teste.com', 'hash', 'CLIENTE')");
            }

            migrar(url, usuario, senha, null);

            try (Connection c = DriverManager.getConnection(url, usuario, senha); var s = c.createStatement()) {
                s.execute("INSERT INTO usuario (codigo, nome, email, senha_hash, perfil) VALUES "
                        + "(gen_random_uuid(), 'Nova', 'nova@teste.com', 'hash', 'CLIENTE')");
                assertTrue(verificado(s, "antiga@teste.com"), "usuário anterior à V6 deve continuar entrando");
                assertFalse(verificado(s, "nova@teste.com"), "usuário novo nasce não verificado");
            }
        } finally {
            try (Connection c = dataSource.getConnection(); var s = c.createStatement()) {
                s.execute("DROP DATABASE IF EXISTS " + banco + " WITH (FORCE)");
            }
        }
    }

    private static void migrar(String url, String usuario, String senha, String alvo) {
        var configuracao = Flyway.configure().dataSource(url, usuario, senha).locations("classpath:db/migration");
        if (alvo != null) {
            configuracao.target(alvo);
        }
        configuracao.load().migrate();
    }

    private static boolean verificado(java.sql.Statement s, String email) throws java.sql.SQLException {
        try (var rs = s.executeQuery("SELECT email_verificado FROM usuario WHERE email = '" + email + "'")) {
            assertTrue(rs.next());
            return rs.getBoolean(1);
        }
    }
}
