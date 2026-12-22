package br.com.juliherms;

import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.juliherms.support.Api;
import br.com.juliherms.support.Dados;
import br.com.juliherms.support.EnviadorCodigoAcessoDeTeste;
import br.com.juliherms.support.RelogioControlavel;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.OffsetDateTime;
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

/** Fatia 7 (T4): falha no envio do e-mail devolve 503 sem deixar desafio órfão. */
@io.quarkus.test.junit.QuarkusTest
class MfaFalhaEnvioApiTest {

    private static final String CODIGO_INVALIDO = "Código inválido ou expirado.";

    @Inject
    EntityManager em;
    @Inject
    EnviadorCodigoAcessoDeTeste envio;
    @Inject
    RelogioControlavel relogio;

    private final Logger loggerDoModulo = Logger.getLogger("br.com.juliherms");
    private final CapturaDeLog captura = new CapturaDeLog();

    /** Guarda as mensagens já formatadas (com parâmetros e causa) dos logs do módulo. */
    private static final class CapturaDeLog extends Handler {
        final List<String> linhas = new CopyOnWriteArrayList<>();

        @Override
        public void publish(LogRecord r) {
            String msg = r instanceof ExtLogRecord e ? e.getFormattedMessage() : r.getMessage();
            linhas.add(msg + (r.getThrown() != null ? " " + r.getThrown() + " " + r.getThrown().getCause() : ""));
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
        envio.restaurar();
        relogio.restaurar();
    }

    private String clienteCadastrado() {
        String email = Dados.email();
        Api.post("/clientes", Dados.cliente(email, Dados.cpf())).statusCode(201);
        return email;
    }

    private String abrirDesafio(String email) {
        return Api.post("/auth/login", Dados.login(email, Dados.SENHA)).statusCode(200).extract().path("desafio");
    }

    private long desafiosDe(String email) {
        return QuarkusTransaction.requiringNew().call(() ->
                em.createQuery("select count(d) from DesafioMfa d where d.usuario.email = :e", Long.class)
                        .setParameter("e", email).getSingleResult());
    }

    private OffsetDateTime ultimoEnvioDe(String desafio) {
        return QuarkusTransaction.requiringNew().call(() ->
                em.createQuery("select d.ultimoEnvioEm from DesafioMfa d where d.codigo = :c", OffsetDateTime.class)
                        .setParameter("c", UUID.fromString(desafio)).getSingleResult());
    }

    private void assertSemDadosInternos(String corpo, String email) {
        assertFalse(corpo.contains(EnviadorCodigoAcessoDeTeste.HOST_INTERNO), "vazou o host: " + corpo);
        assertFalse(corpo.contains(email), "vazou o e-mail: " + corpo);
        assertFalse(corpo.contains("IllegalStateException"), "vazou a exceção: " + corpo);
        assertFalse(corpo.contains("recusou a conexão"), "vazou a mensagem interna: " + corpo);
    }

    @Test
    void deveRetornar503SemCriarDesafioNemEnviarEmailQuandoOEnvioFalharNoLogin() {
        String email = clienteCadastrado();
        envio.falhar();

        String corpo = Api.post("/auth/login", Dados.login(email, Dados.SENHA))
                .statusCode(503).contentType("application/problem+json")
                .body("status", equalTo(503)).body("desafio", nullValue()).body("token", nullValue())
                .extract().asString();

        assertEquals(0, desafiosDe(email));
        assertEquals(0, Api.emailsEnviadosPara(email));
        assertSemDadosInternos(corpo, email);
    }

    @Test
    void deveVoltarAFuncionarDepoisQueOEnvioSeRecuperar() {
        String email = clienteCadastrado();
        envio.falhar();
        Api.post("/auth/login", Dados.login(email, Dados.SENHA)).statusCode(503);
        envio.restaurar();

        String desafio = abrirDesafio(email);

        Api.verificarMfa(desafio, Api.codigoEnviadoPara(email)).statusCode(200);
    }

    @Test
    void deveManterODesafioAnteriorQuandoUmNovoLoginFalharNoEnvio() {
        String email = clienteCadastrado();
        String desafio = abrirDesafio(email);
        String codigo = Api.codigoEnviadoPara(email);
        envio.falhar();

        Api.post("/auth/login", Dados.login(email, Dados.SENHA)).statusCode(503);

        assertEquals(1, desafiosDe(email));
        Api.verificarMfa(desafio, codigo).statusCode(200);
    }

    @Test
    void deveRetornar503EManterOCodigoAnteriorQuandoOEnvioFalharNoReenvio() {
        String email = clienteCadastrado();
        String desafio = abrirDesafio(email);
        String codigo = Api.codigoEnviadoPara(email);
        OffsetDateTime envioOriginal = ultimoEnvioDe(desafio);
        relogio.avancar(Duration.ofSeconds(61));
        envio.falhar();

        String corpo = Api.post("/auth/mfa/reenviar", Map.of("desafio", desafio))
                .statusCode(503).contentType("application/problem+json").extract().asString();

        assertEquals(envioOriginal, ultimoEnvioDe(desafio), "o reenvio fracassado não pode avançar o último envio");
        assertEquals(1, Api.emailsEnviadosPara(email));
        assertSemDadosInternos(corpo, email);
        Api.verificarMfa(desafio, codigo).statusCode(200);
    }

    @Test
    void deveNaoConsumirOIntervaloQuandoOReenvioFalharPoisOClientePodeTentarDeNovo() {
        String email = clienteCadastrado();
        String desafio = abrirDesafio(email);
        relogio.avancar(Duration.ofSeconds(61));
        envio.falhar();
        Api.post("/auth/mfa/reenviar", Map.of("desafio", desafio)).statusCode(503);
        envio.restaurar();

        Api.post("/auth/mfa/reenviar", Map.of("desafio", desafio)).statusCode(200);

        assertEquals(2, Api.emailsEnviadosPara(email));
        Api.verificarMfa(desafio, Api.codigoEnviadoPara(email)).statusCode(200);
    }

    @Test
    void deveNaoRegistrarNoLogOCodigoNemOEmailCompletoQuandoOEnvioFalhar() {
        String email = clienteCadastrado();
        String desafio = abrirDesafio(email);
        relogio.avancar(Duration.ofSeconds(61));
        envio.falhar();
        captura.linhas.clear();

        Api.post("/auth/login", Dados.login(email, Dados.SENHA)).statusCode(503);
        Api.post("/auth/mfa/reenviar", Map.of("desafio", desafio)).statusCode(503);

        String log = String.join("\n", captura.linhas);
        assertTrue(captura.linhas.stream().anyMatch(l -> l.contains("MFA")), "a falha deve ser registrada");
        assertFalse(log.contains(email), "e-mail completo no log: " + log);
        assertFalse(log.matches("(?s).*\\b\\d{6}\\b.*"), "código de acesso no log: " + log);
    }
}
