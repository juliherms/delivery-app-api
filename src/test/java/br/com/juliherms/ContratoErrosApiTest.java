package br.com.juliherms;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;

import br.com.juliherms.support.Api;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Todo erro de entrada deve sair como Problem Details (RFC 7807), sem vazar detalhes internos. */
@QuarkusTest
class ContratoErrosApiTest {

    private static final List<String> POSTS_PUBLICOS =
            List.of("/auth/login", "/clientes", "/entregadores", "/restaurantes");

    @Test
    void deveRetornar400ProblemDetailsParaJsonMalformado() {
        for (String caminho : POSTS_PUBLICOS) {
            given().contentType(ContentType.JSON).body("{\"nome\": ").when().post("/api/v1" + caminho).then()
                    .statusCode(400).contentType("application/problem+json")
                    .body("status", equalTo(400)).body("title", equalTo("Corpo da requisição inválido"));
        }
    }

    @Test
    void deveRetornar400ProblemDetailsParaPostSemCorpo() {
        for (String caminho : POSTS_PUBLICOS) {
            given().contentType(ContentType.JSON).when().post("/api/v1" + caminho).then()
                    .statusCode(400).contentType("application/problem+json")
                    .body("errors.campo", hasItem("corpo"))
                    .body("errors.mensagem", hasItem("Corpo da requisição é obrigatório"));
        }
    }

    @Test
    void deveRetornar400ProblemDetailsParaEnumInvalidoSemVazarDetalhesInternos() {
        var admin = Api.tokenAdmin();
        var r = Api.restaurantePendente();
        given().auth().oauth2(admin).contentType(ContentType.JSON).body("{\"status\":\"XYZ\"}")
                .when().patch("/api/v1/admin/restaurantes/" + r.codigo() + "/status").then()
                .statusCode(400).contentType("application/problem+json")
                .body(not(containsString("objectName"))).body(not(containsString("attributeName")));
    }

    @Test
    void deveRetornar400ProblemDetailsParaTipoErradoNoCampo() {
        given().contentType(ContentType.JSON).body("{\"email\":{\"a\":1},\"senha\":\"x\"}")
                .when().post("/api/v1/auth/login").then()
                .statusCode(400).contentType("application/problem+json");
    }

    @Test
    void deveRetornar400ProblemDetailsParaOperacoesAutenticadasSemCorpo() {
        var dono = Api.restaurantePendente();
        for (String[] op : new String[][] {
                {"POST", "/restaurantes/me/categorias"}, {"POST", "/restaurantes/me/produtos"},
                {"PATCH", "/restaurantes/me/abertura"}}) {
            Api.enviar(op[0], dono.token(), op[1], null).statusCode(400).contentType("application/problem+json")
                    .body("errors.campo", hasItem("corpo"));
        }
        var cliente = Api.cadastrarClienteELogar();
        Api.enviar("PUT", cliente, "/clientes/me", null).statusCode(400).contentType("application/problem+json");
    }
}
