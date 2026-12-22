package br.com.juliherms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.juliherms.auth.infra.UsuarioRepository;
import br.com.juliherms.support.Api;
import br.com.juliherms.support.Dados;
import br.com.juliherms.support.RelogioControlavel;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.jboss.logmanager.ExtLogRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Fatia 7 (T5): o código de acesso e os demais segredos da MFA não vazam em log, resposta HTTP nem banco, e os logs
 * identificam usuário e desafio pelo {@code codigo} (UUID), nunca pelo e-mail.
 */
@io.quarkus.test.junit.QuarkusTest
class MfaPrivacidadeApiTest {

    private static final String MFA = "MfaService";

    @Inject
    EntityManager em;
    @Inject
    UsuarioRepository usuarios;
    @Inject
    RelogioControlavel relogio;

    private final Logger loggerDoModulo = Logger.getLogger("br.com.juliherms");
    private final Captura captura = new Captura();

    private record Linha(String logger, String texto) {
    }

    private static final class Captura extends Handler {
        final List<Linha> linhas = new CopyOnWriteArrayList<>();

        @Override
        public void publish(LogRecord r) {
            String msg = r instanceof ExtLogRecord e ? e.getFormattedMessage() : r.getMessage();
            linhas.add(new Linha(r.getLoggerName(), msg + (r.getThrown() != null ? " " + r.getThrown() : "")));
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    }

    @BeforeEach
    void capturarLogs() {
        loggerDoModulo.addHandler(captura);
    }

    @AfterEach
    void restaurar() {
        loggerDoModulo.removeHandler(captura);
        relogio.restaurar();
    }

    /** Tudo o que a jornada devolveu ou registrou, para a varredura. */
    private record Jornada(String email, UUID usuario, String desafio, List<String> codigos, List<String> respostas) {
    }

    private String corpo(ValidatableResponse r, List<String> respostas) {
        String texto = r.extract().body().asString();
        respostas.add(texto);
        return texto;
    }

    /**
     * Login, código errado, reenvio cedo demais (429), reenvio válido, código antigo (errado), código novo (certo),
     * código já usado, e um segundo desafio esgotado por erros seguido de reenvio recusado.
     */
    private Jornada percorrer() {
        String email = Dados.email();
        Api.post("/clientes", Dados.cliente(email, Dados.cpf())).statusCode(201);
        var respostas = new ArrayList<String>();
        var codigos = new ArrayList<String>();

        var login = Api.post("/auth/login", Dados.login(email, Dados.SENHA)).statusCode(200);
        String desafio = login.extract().path("desafio");
        respostas.add(login.extract().body().asString());
        String primeiro = Api.codigoEnviadoPara(email);
        codigos.add(primeiro);

        corpo(Api.verificarMfa(desafio, errado(primeiro, 1)).statusCode(401), respostas);
        corpo(Api.post("/auth/mfa/reenviar", Map.of("desafio", desafio)).statusCode(429), respostas);
        relogio.avancar(Duration.ofSeconds(61));
        corpo(Api.post("/auth/mfa/reenviar", Map.of("desafio", desafio)).statusCode(200), respostas);
        String segundo = Api.codigoEnviadoPara(email);
        codigos.add(segundo);
        corpo(Api.verificarMfa(desafio, primeiro).statusCode(401), respostas);
        corpo(Api.verificarMfa(desafio, segundo).statusCode(200), respostas);
        corpo(Api.verificarMfa(desafio, segundo).statusCode(401), respostas);

        var login2 = Api.post("/auth/login", Dados.login(email, Dados.SENHA)).statusCode(200);
        String desafio2 = login2.extract().path("desafio");
        respostas.add(login2.extract().body().asString());
        String terceiro = Api.codigoEnviadoPara(email);
        codigos.add(terceiro);
        for (int i = 1; i <= 5; i++) {
            corpo(Api.verificarMfa(desafio2, errado(terceiro, i)).statusCode(401), respostas);
        }
        relogio.avancar(Duration.ofSeconds(61));
        corpo(Api.post("/auth/mfa/reenviar", Map.of("desafio", desafio2)).statusCode(401), respostas);

        UUID usuario = QuarkusTransaction.requiringNew().call(() -> usuarios.buscarPorEmail(email).orElseThrow().getCodigo());
        return new Jornada(email, usuario, desafio2, codigos, respostas);
    }

    private static String errado(String certo, int deslocamento) {
        return String.format("%06d", (Integer.parseInt(certo) + deslocamento) % 1_000_000);
    }

    @Test
    void deveNaoExporOCodigoDeAcessoEmLogNemEmRespostaHttp() {
        var j = percorrer();

        assertFalse(captura.linhas.isEmpty());
        for (String codigo : j.codigos()) {
            for (var linha : captura.linhas) {
                assertFalse(linha.texto().contains(codigo), "código no log: " + linha.texto());
            }
            for (String resposta : j.respostas()) {
                assertFalse(resposta.contains(codigo), "código na resposta: " + resposta);
            }
        }
    }

    @Test
    void deveGuardarNoBancoSoOHashDoCodigoSemSenhaNemCodigoEmTextoPuro() {
        String email = Dados.email();
        Api.post("/clientes", Dados.cliente(email, Dados.cpf())).statusCode(201);
        String desafio = Api.post("/auth/login", Dados.login(email, Dados.SENHA)).statusCode(200).extract().path("desafio");
        String codigo = Api.codigoEnviadoPara(email);

        @SuppressWarnings("unchecked")
        List<Object[]> linhas = QuarkusTransaction.requiringNew().call(() -> em.createNativeQuery(
                "select d.codigo_hash, u.nome, u.email, u.senha_hash from desafio_mfa d join usuario u on u.id = d.usuario_id "
                        + "where d.codigo = :c").setParameter("c", UUID.fromString(desafio)).getResultList());

        assertEquals(1, linhas.size());
        String hash = (String) linhas.get(0)[0];
        assertNotEquals(codigo, hash);
        assertFalse(hash.contains(codigo));
        assertEquals(64, hash.length());
        for (Object coluna : linhas.get(0)) {
            assertFalse(((String) coluna).contains(codigo), "código em texto puro no banco: " + coluna);
        }
        // O hash é do código com o segredo: não é um hash simples (SHA-256 puro) do código.
        assertNotEquals(sha256(codigo), hash);
    }

    @Test
    void deveIdentificarUsuarioEDesafioEmTodoLogDaMfaSemExporEmailSenhaNemToken() {
        var j = percorrer();

        var daMfa = captura.linhas.stream().filter(l -> l.logger() != null && l.logger().endsWith(MFA)).toList();
        assertTrue(daMfa.size() >= 8, "poucas linhas de log da MFA: " + daMfa);
        for (var linha : daMfa) {
            assertTrue(linha.texto().contains("usuario=" + j.usuario()), "sem o codigo do usuario: " + linha.texto());
            assertTrue(linha.texto().matches(".*desafio=[0-9a-f-]{36}.*"), "sem o codigo do desafio: " + linha.texto());
        }
        for (var linha : captura.linhas) {
            String t = linha.texto();
            assertFalse(t.toLowerCase().contains(j.email().toLowerCase()), "e-mail no log: " + t);
            assertFalse(t.contains(Dados.SENHA), "senha no log: " + t);
            assertFalse(t.contains("eyJ"), "token no log: " + t);
        }
    }

    private static String sha256(String texto) {
        try {
            var d = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(texto.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(d);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
