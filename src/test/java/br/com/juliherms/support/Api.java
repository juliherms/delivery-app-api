package br.com.juliherms.support;

import static io.restassured.RestAssured.given;

import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import java.util.Map;

/** Chamadas HTTP reutilizáveis nos testes. */
public final class Api {

    private Api() {
    }

    public static ValidatableResponse post(String caminho, Object corpo) {
        return given().contentType(ContentType.JSON).body(corpo).when().post("/api/v1" + caminho).then();
    }

    public static String tokenDe(String email, String senha) {
        return post("/auth/login", Map.of("email", email, "senha", senha))
                .statusCode(200).extract().path("token");
    }

    public static String cadastrarClienteELogar() {
        String email = Dados.email();
        post("/clientes", Dados.cliente(email, Dados.cpf())).statusCode(201);
        return tokenDe(email, Dados.SENHA);
    }
}
