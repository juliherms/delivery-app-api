package br.com.juliherms;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.juliherms.auth.infra.UsuarioRepository;
import br.com.juliherms.support.Api;
import br.com.juliherms.support.Dados;
import br.com.juliherms.support.RelogioControlavel;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.restassured.path.json.JsonPath;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Fatia 7 (T1): login do cliente em dois passos e verificação do e-mail. */
@io.quarkus.test.junit.QuarkusTest
class MfaApiTest {

    private static final String UUID_REGEX = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
    private static final String CODIGO_INVALIDO = "Código inválido ou expirado.";

    @Inject
    EntityManager em;
    @Inject
    UsuarioRepository usuarios;
    @Inject
    RelogioControlavel relogio;

    @AfterEach
    void restaurarRelogio() {
        relogio.restaurar();
    }

    private String clienteCadastrado() {
        String email = Dados.email();
        Api.post("/clientes", Dados.cliente(email, Dados.cpf())).statusCode(201);
        return email;
    }

    private boolean emailVerificado(String email) {
        return QuarkusTransaction.requiringNew().call(() ->
                usuarios.buscarPorEmail(email).orElseThrow().isEmailVerificado());
    }

    private JsonPath claims(String jwt) {
        String payload = new String(Base64.getUrlDecoder().decode(jwt.split("\\.")[1]),
                java.nio.charset.StandardCharsets.UTF_8);
        return JsonPath.from(payload);
    }

    @Test
    void deveCadastrarClienteComEmailNaoVerificadoESemEnviarEmail() {
        String email = clienteCadastrado();

        assertFalse(emailVerificado(email));
        assertEquals(0, Api.emailsEnviadosPara(email));
    }

    @Test
    void deveDevolverDesafioEEnviarCodigoQuandoClienteLogaComSenhaCorreta() {
        String email = clienteCadastrado();

        var resposta = Api.post("/auth/login", Dados.login(email, Dados.SENHA))
                .statusCode(200)
                .body("desafio", matchesPattern(UUID_REGEX))
                .body("expiraEm", org.hamcrest.Matchers.notNullValue())
                .body("token", nullValue())
                .extract();

        assertEquals(1, Api.emailsEnviadosPara(email));
        String codigo = Api.codigoEnviadoPara(email);
        assertTrue(codigo.matches("\\d{6}"));

        // O banco guarda só o hash do código, nunca o código.
        String hash = QuarkusTransaction.requiringNew().call(() ->
                em.createQuery("select d.codigoHash from DesafioMfa d where d.codigo = :c", String.class)
                        .setParameter("c", UUID.fromString(resposta.path("desafio"))).getSingleResult());
        assertNotEquals(codigo, hash);
        assertEquals(64, hash.length());
    }

    @Test
    void deveEmitirJwtEVerificarEmailQuandoCodigoCorreto() {
        String email = clienteCadastrado();
        String desafio = Api.post("/auth/login", Dados.login(email, Dados.SENHA))
                .statusCode(200).extract().path("desafio");

        var resposta = Api.verificarMfa(desafio, Api.codigoEnviadoPara(email))
                .statusCode(200).body("expiresIn", equalTo(3600)).extract();

        JsonPath c = claims(resposta.path("token"));
        assertEquals(email, c.getString("email"));
        assertEquals("CLIENTE", c.getString("groups[0]"));
        assertEquals(3600, c.getLong("exp") - c.getLong("iat"));
        assertEquals(QuarkusTransaction.requiringNew().call(() ->
                usuarios.buscarPorEmail(email).orElseThrow().getCodigo().toString()), c.getString("sub"));
        assertTrue(emailVerificado(email));

        // O JWT obtido pela MFA funciona como qualquer outro.
        given().auth().oauth2(resposta.path("token")).when().get("/api/v1/clientes/me")
                .then().statusCode(200).body("email", equalTo(email));
    }

    @Test
    void deveDevolverMesmaFormaDeRespostaParaClienteVerificadoENaoVerificado() {
        String email = clienteCadastrado();

        var naoVerificado = Api.post("/auth/login", Dados.login(email, Dados.SENHA)).statusCode(200).extract();
        Api.tokenDe(email, Dados.SENHA); // conclui a MFA e verifica o e-mail
        assertTrue(emailVerificado(email));
        var verificado = Api.post("/auth/login", Dados.login(email, Dados.SENHA)).statusCode(200).extract();

        assertEquals(Set.of("desafio", "expiraEm"), naoVerificado.<Map<String, Object>>path("$").keySet());
        assertEquals(naoVerificado.<Map<String, Object>>path("$").keySet(),
                verificado.<Map<String, Object>>path("$").keySet());
    }

    @Test
    void deveRetornar401IgualESemEmailParaSenhaErradaEmailInexistenteEClienteInativo() {
        String email = clienteCadastrado();
        String inativo = clienteCadastrado();
        QuarkusTransaction.requiringNew().run(() ->
                em.createQuery("update Usuario u set u.ativo = false where u.email = :e")
                        .setParameter("e", inativo).executeUpdate());

        String senhaErrada = Api.post("/auth/login", Dados.login(email, "outraSenha123"))
                .statusCode(401).extract().asString();
        String inexistente = Api.post("/auth/login", Dados.login(Dados.email(), "outraSenha123"))
                .statusCode(401).extract().asString();
        String inativoResp = Api.post("/auth/login", Dados.login(inativo, Dados.SENHA))
                .statusCode(401).extract().asString();

        assertEquals(senhaErrada, inexistente);
        assertEquals(senhaErrada, inativoResp);
        assertTrue(senhaErrada.contains("Credenciais inválidas."));
        assertEquals(0, Api.emailsEnviadosPara(email));
        assertEquals(0, Api.emailsEnviadosPara(inativo));
    }

    @Test
    void deveRetornar401EContarTentativaQuandoCodigoErrado() {
        String email = clienteCadastrado();
        String desafio = Api.post("/auth/login", Dados.login(email, Dados.SENHA))
                .statusCode(200).extract().path("desafio");
        String certo = Api.codigoEnviadoPara(email);
        String errado = certo.equals("000000") ? "111111" : "000000";

        Api.verificarMfa(desafio, errado).statusCode(401).body("detail", equalTo(CODIGO_INVALIDO));

        int tentativas = QuarkusTransaction.requiringNew().call(() ->
                em.createQuery("select d.tentativas from DesafioMfa d where d.codigo = :c", Integer.class)
                        .setParameter("c", UUID.fromString(desafio)).getSingleResult());
        assertEquals(1, tentativas);
        assertFalse(emailVerificado(email));
    }

    @Test
    void deveRetornar401QuandoDesafioNaoExiste() {
        Api.verificarMfa(UUID.randomUUID().toString(), "123456")
                .statusCode(401).body("detail", equalTo(CODIGO_INVALIDO));
    }

    @Test
    void deveRetornar401AoReaproveitarDesafioJaConcluido() {
        String email = clienteCadastrado();
        String desafio = Api.post("/auth/login", Dados.login(email, Dados.SENHA))
                .statusCode(200).extract().path("desafio");
        String codigo = Api.codigoEnviadoPara(email);

        Api.verificarMfa(desafio, codigo).statusCode(200);
        Api.verificarMfa(desafio, codigo).statusCode(401).body("detail", equalTo(CODIGO_INVALIDO));
    }

    @Test
    void deveManterApenasOUltimoDesafioDoCliente() {
        String email = clienteCadastrado();
        String primeiro = Api.post("/auth/login", Dados.login(email, Dados.SENHA))
                .statusCode(200).extract().path("desafio");
        String codigoPrimeiro = Api.codigoEnviadoPara(email);
        String segundo = Api.post("/auth/login", Dados.login(email, Dados.SENHA))
                .statusCode(200).extract().path("desafio");
        assertNotEquals(primeiro, segundo);

        Api.verificarMfa(primeiro, codigoPrimeiro).statusCode(401);
        Api.verificarMfa(segundo, Api.codigoEnviadoPara(email)).statusCode(200);
    }

    @Test
    void deveManterLoginDiretoParaRestauranteEntregadorEAdmin() {
        String emailEntregador = Dados.email();
        Api.post("/entregadores", Dados.entregador(emailEntregador, Dados.cpf())).statusCode(201);
        String emailRestaurante = Dados.email();
        Api.post("/restaurantes", Dados.restaurante(emailRestaurante, Dados.cnpj())).statusCode(201);

        for (var login : new Map[] {Dados.login(emailEntregador, Dados.SENHA),
                Dados.login(emailRestaurante, Dados.SENHA), Dados.login(Api.ADMIN_EMAIL, Api.ADMIN_SENHA)}) {
            Api.post("/auth/login", login).statusCode(200)
                    .body("token", not(nullValue())).body("expiresIn", equalTo(3600)).body("desafio", nullValue());
        }
        assertEquals(0, Api.emailsEnviadosPara(emailEntregador));
        assertEquals(0, Api.emailsEnviadosPara(emailRestaurante));
    }

    @Test
    void deveRejeitarCodigoOuDesafioComFormatoInvalido() {
        String desafio = UUID.randomUUID().toString();

        Api.verificarMfa(desafio, "12345").statusCode(400).body("errors.campo", hasItem("codigo"));
        Api.verificarMfa(desafio, "abcdef").statusCode(400).body("errors.campo", hasItem("codigo"));
        Api.verificarMfa(desafio, "1234567").statusCode(400).body("errors.campo", hasItem("codigo"));
        Api.post("/auth/mfa/verificar", Map.of("desafio", "nao-e-uuid", "codigo", "123456")).statusCode(400)
                .contentType("application/problem+json");
        Api.post("/auth/mfa/verificar", Map.of("codigo", "123456")).statusCode(400)
                .body("errors.campo", hasItem("desafio"));
        Api.enviar("POST", null, "/auth/mfa/verificar", null).statusCode(400)
                .body("errors.campo", hasItem("corpo"));
    }

    private String abrirDesafio(String email) {
        return Api.post("/auth/login", Dados.login(email, Dados.SENHA)).statusCode(200).extract().path("desafio");
    }

    private String codigoErradoDiferenteDe(String certo) {
        return certo.equals("000000") ? "111111" : "000000";
    }

    private int tentativasDe(String desafio) {
        return QuarkusTransaction.requiringNew().call(() ->
                em.createQuery("select d.tentativas from DesafioMfa d where d.codigo = :c", Integer.class)
                        .setParameter("c", UUID.fromString(desafio)).getSingleResult());
    }

    @Test
    void deveInvalidarODesafioAposCincoCodigosErradosMesmoComOCodigoCerto() {
        String email = clienteCadastrado();
        String desafio = abrirDesafio(email);
        String certo = Api.codigoEnviadoPara(email);

        for (int i = 0; i < 5; i++) {
            Api.verificarMfa(desafio, codigoErradoDiferenteDe(certo)).statusCode(401);
        }
        Api.verificarMfa(desafio, certo).statusCode(401).body("detail", equalTo(CODIGO_INVALIDO));

        assertEquals(5, tentativasDe(desafio));
        assertFalse(emailVerificado(email));
    }

    @Test
    void deveAceitarOCodigoCertoAposQuatroErros() {
        String email = clienteCadastrado();
        String desafio = abrirDesafio(email);
        String certo = Api.codigoEnviadoPara(email);

        for (int i = 0; i < 4; i++) {
            Api.verificarMfa(desafio, codigoErradoDiferenteDe(certo)).statusCode(401);
        }
        Api.verificarMfa(desafio, certo).statusCode(200);
    }

    @Test
    void deveRecusarOCodigoCertoDepoisDeDezMinutos() {
        String email = clienteCadastrado();
        String desafio = abrirDesafio(email);
        String codigo = Api.codigoEnviadoPara(email);

        relogio.avancar(Duration.ofMinutes(10).plusSeconds(1));

        Api.verificarMfa(desafio, codigo).statusCode(401).body("detail", equalTo(CODIGO_INVALIDO));
        assertFalse(emailVerificado(email));
    }

    @Test
    void deveAceitarOCodigoAindaDentroDaValidade() {
        String email = clienteCadastrado();
        String desafio = abrirDesafio(email);
        String codigo = Api.codigoEnviadoPara(email);

        relogio.avancar(Duration.ofMinutes(9).plusSeconds(59));

        Api.verificarMfa(desafio, codigo).statusCode(200);
    }

    @Test
    void deveContarATentativaNoDesafioDoOutroClienteQuandoOCodigoEDeOutro() {
        String emailA = clienteCadastrado();
        String emailB = clienteCadastrado();
        String desafioA = abrirDesafio(emailA);
        String codigoA = Api.codigoEnviadoPara(emailA);
        String desafioB = abrirDesafio(emailB);
        String codigoB = Api.codigoEnviadoPara(emailB);
        // Evita o falso positivo raro de dois códigos iguais.
        if (codigoA.equals(codigoB)) {
            return;
        }

        Api.verificarMfa(desafioB, codigoA).statusCode(401).body("detail", equalTo(CODIGO_INVALIDO));

        assertEquals(1, tentativasDe(desafioB));
        assertEquals(0, tentativasDe(desafioA));
        // O desafio de A segue válido e o de B também, com o código dele.
        Api.verificarMfa(desafioA, codigoA).statusCode(200);
        Api.verificarMfa(desafioB, codigoB).statusCode(200);
    }

    @Test
    void deveRecusarQuandoOClienteForInativadoEntreOsDoisPassos() {
        String email = clienteCadastrado();
        String desafio = abrirDesafio(email);
        String codigo = Api.codigoEnviadoPara(email);
        QuarkusTransaction.requiringNew().run(() ->
                em.createQuery("update Usuario u set u.ativo = false where u.email = :e")
                        .setParameter("e", email).executeUpdate());

        Api.verificarMfa(desafio, codigo).statusCode(401).body("token", nullValue())
                .body("detail", equalTo(CODIGO_INVALIDO));
        assertFalse(emailVerificado(email));
    }

    @Test
    void deveDevolverAMesmaRespostaParaQualquerMotivoDeCodigoInvalido() {
        String email = clienteCadastrado();
        String desafio = abrirDesafio(email);
        String codigo = Api.codigoEnviadoPara(email);
        String errado = codigoErradoDiferenteDe(codigo);

        String inexistente = Api.verificarMfa(UUID.randomUUID().toString(), codigo).statusCode(401).extract().asString();
        String codigoErrado = Api.verificarMfa(desafio, errado).statusCode(401).extract().asString();
        for (int i = 0; i < 4; i++) {
            Api.verificarMfa(desafio, errado).statusCode(401);
        }
        String esgotado = Api.verificarMfa(desafio, codigo).statusCode(401).extract().asString();

        String desafioExpirado = abrirDesafio(email);
        String codigoExpirado = Api.codigoEnviadoPara(email);
        relogio.avancar(Duration.ofMinutes(11));
        String expirado = Api.verificarMfa(desafioExpirado, codigoExpirado).statusCode(401).extract().asString();

        assertEquals(inexistente, codigoErrado);
        assertEquals(inexistente, esgotado);
        assertEquals(inexistente, expirado);
    }

    private int emailsPara(String email) {
        return Api.emailsEnviadosPara(email);
    }

    private io.restassured.response.ValidatableResponse reenviar(String desafio) {
        return Api.post("/auth/mfa/reenviar", Map.of("desafio", desafio));
    }

    @Test
    void deveRetornar429SemEnviarEmailQuandoReenviarAntesDe60SegundosEManterOCodigoAnterior() {
        String email = clienteCadastrado();
        String desafio = abrirDesafio(email);
        String codigo = Api.codigoEnviadoPara(email);

        reenviar(desafio).statusCode(429).contentType("application/problem+json").body("status", equalTo(429));

        assertEquals(1, emailsPara(email));
        Api.verificarMfa(desafio, codigo).statusCode(200);
    }

    @Test
    void deveReenviarDepoisDe60SegundosInvalidandoOCodigoAntigo() {
        String email = clienteCadastrado();
        String desafio = abrirDesafio(email);
        String antigo = Api.codigoEnviadoPara(email);
        relogio.avancar(Duration.ofSeconds(61));

        var resposta = reenviar(desafio).statusCode(200).body("desafio", equalTo(desafio)).extract();

        assertEquals(2, emailsPara(email));
        String novo = Api.codigoEnviadoPara(email);
        org.junit.jupiter.api.Assumptions.assumeFalse(antigo.equals(novo), "códigos iguais por acaso");
        assertTrue(resposta.path("expiraEm") != null);
        Api.verificarMfa(desafio, antigo).statusCode(401).body("detail", equalTo(CODIGO_INVALIDO));
        Api.verificarMfa(desafio, novo).statusCode(200);
    }

    @Test
    void deveRespeitarOLimiteExatoDeSessentaSegundos() {
        String email = clienteCadastrado();
        String desafio = abrirDesafio(email);

        relogio.avancar(Duration.ofSeconds(59));
        reenviar(desafio).statusCode(429);
        relogio.avancar(Duration.ofSeconds(1));
        reenviar(desafio).statusCode(200);

        assertEquals(2, emailsPara(email));
    }

    @Test
    void deveRenovarAValidadeERecuperarUmDesafioExpirado() {
        String email = clienteCadastrado();
        String desafio = abrirDesafio(email);
        String codigoExpirado = Api.codigoEnviadoPara(email);
        relogio.avancar(Duration.ofMinutes(11));
        Api.verificarMfa(desafio, codigoExpirado).statusCode(401);

        reenviar(desafio).statusCode(200);

        Api.verificarMfa(desafio, Api.codigoEnviadoPara(email)).statusCode(200);
    }

    @Test
    void deveManterAsTentativasErradasAoReenviarSemDarPalpitesIlimitados() {
        String email = clienteCadastrado();
        String desafio = abrirDesafio(email);
        String primeiro = Api.codigoEnviadoPara(email);
        for (int i = 0; i < 3; i++) {
            Api.verificarMfa(desafio, codigoErradoDiferenteDe(primeiro)).statusCode(401);
        }
        relogio.avancar(Duration.ofSeconds(61));
        reenviar(desafio).statusCode(200);
        String novo = Api.codigoEnviadoPara(email);

        for (int i = 0; i < 2; i++) {
            Api.verificarMfa(desafio, codigoErradoDiferenteDe(novo)).statusCode(401);
        }

        assertEquals(5, tentativasDe(desafio));
        Api.verificarMfa(desafio, novo).statusCode(401).body("detail", equalTo(CODIGO_INVALIDO));
    }

    @Test
    void deveRetornar401SemEnviarEmailQuandoReenviarDesafioInexistenteConcluidoOuEsgotado() {
        assertEquals(CODIGO_INVALIDO, reenviar(UUID.randomUUID().toString()).statusCode(401).extract().path("detail"));

        String concluido = clienteCadastrado();
        String desafioConcluido = abrirDesafio(concluido);
        Api.verificarMfa(desafioConcluido, Api.codigoEnviadoPara(concluido)).statusCode(200);
        relogio.avancar(Duration.ofSeconds(61));
        reenviar(desafioConcluido).statusCode(401).body("detail", equalTo(CODIGO_INVALIDO));
        assertEquals(1, emailsPara(concluido));

        String esgotado = clienteCadastrado();
        String desafioEsgotado = abrirDesafio(esgotado);
        String codigo = Api.codigoEnviadoPara(esgotado);
        for (int i = 0; i < 5; i++) {
            Api.verificarMfa(desafioEsgotado, codigoErradoDiferenteDe(codigo)).statusCode(401);
        }
        reenviar(desafioEsgotado).statusCode(401).body("detail", equalTo(CODIGO_INVALIDO));
        assertEquals(1, emailsPara(esgotado));
    }

    @Test
    void deveRetornar401AoReenviarQuandoOClienteForInativado() {
        String email = clienteCadastrado();
        String desafio = abrirDesafio(email);
        QuarkusTransaction.requiringNew().run(() ->
                em.createQuery("update Usuario u set u.ativo = false where u.email = :e")
                        .setParameter("e", email).executeUpdate());
        relogio.avancar(Duration.ofSeconds(61));

        reenviar(desafio).statusCode(401).body("detail", equalTo(CODIGO_INVALIDO));
        assertEquals(1, emailsPara(email));
    }

    @Test
    void deveRejeitarReenvioSemDesafioOuComDesafioInvalido() {
        Api.post("/auth/mfa/reenviar", Map.of()).statusCode(400).body("errors.campo", hasItem("desafio"));
        Api.post("/auth/mfa/reenviar", Map.of("desafio", "nao-e-uuid")).statusCode(400)
                .contentType("application/problem+json");
        Api.enviar("POST", null, "/auth/mfa/reenviar", null).statusCode(400).body("errors.campo", hasItem("corpo"));
    }
}
