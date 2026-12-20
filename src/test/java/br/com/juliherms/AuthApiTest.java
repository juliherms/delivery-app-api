package br.com.juliherms;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import br.com.juliherms.auth.application.AdminInicialService;
import br.com.juliherms.auth.domain.Perfil;
import br.com.juliherms.auth.infra.UsuarioRepository;
import br.com.juliherms.support.Api;
import br.com.juliherms.support.Dados;
import io.restassured.path.json.JsonPath;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.util.Base64;
import org.junit.jupiter.api.Test;

@io.quarkus.test.junit.QuarkusTest
class AuthApiTest {

    @Inject
    EntityManager em;
    @Inject
    UsuarioRepository usuarios;
    @Inject
    AdminInicialService adminInicial;

    private static JsonPath claims(String jwt) {
        String payload = new String(Base64.getUrlDecoder().decode(jwt.split("\\.")[1]),
                java.nio.charset.StandardCharsets.UTF_8);
        return JsonPath.from(payload);
    }

    @Test
    void deveEmitirJwtComClaimsEExpiracaoDeUmaHoraNoLogin() {
        String email = Dados.email();
        Api.post("/clientes", Dados.cliente(email, Dados.cpf())).statusCode(201);

        var resposta = Api.post("/auth/login", Dados.login(email, Dados.SENHA))
                .statusCode(200).body("expiresIn", equalTo(3600)).extract();
        JsonPath c = claims(resposta.path("token"));

        assertEquals(email, c.getString("email"));
        assertEquals("CLIENTE", c.getString("groups[0]"));
        assertFalse(c.getString("sub").isBlank());
        assertEquals(3600, c.getLong("exp") - c.getLong("iat"));
    }

    @Test
    void deveAceitarLoginComEmailEmOutraCaixa() {
        String email = Dados.email();
        Api.post("/clientes", Dados.cliente(email, Dados.cpf())).statusCode(201);
        Api.post("/auth/login", Dados.login(email.toUpperCase(), Dados.SENHA)).statusCode(200);
    }

    @Test
    void deveRetornar401ComMensagemIgualParaSenhaErradaEUsuarioInexistente() {
        String email = Dados.email();
        Api.post("/clientes", Dados.cliente(email, Dados.cpf())).statusCode(201);

        String senhaErrada = Api.post("/auth/login", Dados.login(email, "outraSenha123"))
                .statusCode(401).extract().asString();
        String inexistente = Api.post("/auth/login", Dados.login(Dados.email(), "outraSenha123"))
                .statusCode(401).extract().asString();
        assertEquals(senhaErrada, inexistente);
    }

    @Test
    void deveRetornar401ComMensagemIgualParaUsuarioInativo() {
        String email = Dados.email();
        Api.post("/clientes", Dados.cliente(email, Dados.cpf())).statusCode(201);
        String senhaErrada = Api.post("/auth/login", Dados.login(email, "outraSenha123"))
                .statusCode(401).extract().asString();

        QuarkusTransaction.requiringNew().run(() ->
                em.createQuery("update Usuario u set u.ativo = false where u.email = :e")
                        .setParameter("e", email).executeUpdate());

        String inativo = Api.post("/auth/login", Dados.login(email, Dados.SENHA))
                .statusCode(401).extract().asString();
        assertEquals(senhaErrada, inativo);
    }

    @Test
    void devePermitirLoginDeEntregadorPendenteDeAprovacao() {
        String email = Dados.email();
        Api.post("/entregadores", Dados.entregador(email, Dados.cpf())).statusCode(201);
        Api.post("/auth/login", Dados.login(email, Dados.SENHA)).statusCode(200);
    }

    @Test
    void deveRejeitarLoginSemCampos() {
        Api.post("/auth/login", java.util.Map.of("email", "")).statusCode(400)
                .body("errors.campo", hasItem("email"));
    }

    @Test
    void deveRetornar401EmClientesMeSemToken() {
        given().when().get("/api/v1/clientes/me").then().statusCode(401);
    }

    @Test
    void deveRetornar403EmClientesMeComTokenDeEntregador() {
        String email = Dados.email();
        Api.post("/entregadores", Dados.entregador(email, Dados.cpf())).statusCode(201);
        String token = Api.tokenDe(email, Dados.SENHA);
        given().auth().oauth2(token).when().get("/api/v1/clientes/me").then().statusCode(403);
    }

    @Test
    void deveConsultarEAtualizarOProprioCliente() {
        String email = Dados.email();
        Api.post("/clientes", Dados.cliente(email, Dados.cpf())).statusCode(201);
        String token = Api.tokenDe(email, Dados.SENHA);

        given().auth().oauth2(token).when().get("/api/v1/clientes/me")
                .then().statusCode(200).body("email", equalTo(email)).body("nome", equalTo("Ana Cliente"));

        given().auth().oauth2(token).contentType(ContentType.JSON)
                .body(java.util.Map.of("nome", "Ana Silva", "telefone", "11888887777"))
                .when().put("/api/v1/clientes/me")
                .then().statusCode(200).body("nome", equalTo("Ana Silva")).body("telefone", equalTo("11888887777"));

        given().auth().oauth2(token).when().get("/api/v1/clientes/me")
                .then().statusCode(200).body("nome", equalTo("Ana Silva"));
    }

    @Test
    void deveManterEmailAoAtualizarOCliente() {
        String email = Dados.email();
        Api.post("/clientes", Dados.cliente(email, Dados.cpf())).statusCode(201);
        String token = Api.tokenDe(email, Dados.SENHA);
        given().auth().oauth2(token).contentType(ContentType.JSON)
                .body(java.util.Map.of("nome", "X", "telefone", "1", "email", "outro@x.com", "cpf", "00000000000"))
                .when().put("/api/v1/clientes/me")
                .then().statusCode(200).body("email", equalTo(email));
    }

    @Test
    void deveTerAdminInicialCriadoNaInicializacaoELogar() {
        Api.post("/auth/login", Dados.login("admin@delivery.test", "senhaAdmin123"))
                .statusCode(200);
    }

    @Test
    void naoDeveCriarNovoAdminNemSobrescreverSenhaQuandoJaExiste() {
        boolean criou = adminInicial.garantirAdmin();
        assertFalse(criou);
        assertEquals(1, usuarios.count("perfil", Perfil.ADMIN));
        Api.post("/auth/login", Dados.login("admin@delivery.test", "senhaAdmin123")).statusCode(200);
    }
}
