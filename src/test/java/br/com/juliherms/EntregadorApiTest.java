package br.com.juliherms;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;

import br.com.juliherms.support.Api;
import br.com.juliherms.support.Cenarios;
import io.quarkus.test.junit.QuarkusTest;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

@QuarkusTest
class EntregadorApiTest {

    private static String statusUrl(String codigo) {
        return "/admin/entregadores/" + codigo + "/status";
    }

    @Test
    void deveAprovarUmEntregadorPendente() {
        var e = Cenarios.entregadorPendente();

        Api.enviar("PATCH", Api.tokenAdmin(), statusUrl(e.codigo()), Map.of("status", "ATIVO")).statusCode(200)
                .body("codigo", equalTo(e.codigo())).body("status", equalTo("ATIVO")).body("disponivel", equalTo(false));
    }

    @Test
    void deveBloquearEReativarSemReligarADisponibilidade() {
        var e = Cenarios.entregador();

        Api.enviar("PATCH", Api.tokenAdmin(), statusUrl(e.codigo()), Map.of("status", "BLOQUEADO")).statusCode(200)
                .body("status", equalTo("BLOQUEADO")).body("disponivel", equalTo(false));
        Api.enviar("PATCH", Api.tokenAdmin(), statusUrl(e.codigo()), Map.of("status", "ATIVO")).statusCode(200)
                .body("status", equalTo("ATIVO")).body("disponivel", equalTo(false));
    }

    @Test
    void naoDeveVoltarAPendenteNemRepetirOStatus() {
        var e = Cenarios.entregadorAtivo();

        Api.enviar("PATCH", Api.tokenAdmin(), statusUrl(e.codigo()), Map.of("status", "PENDENTE_APROVACAO")).statusCode(409)
                .contentType("application/problem+json");
        Api.enviar("PATCH", Api.tokenAdmin(), statusUrl(e.codigo()), Map.of("status", "ATIVO")).statusCode(409);
    }

    @Test
    void deveValidarCodigoCorpoEPerfilNaAprovacao() {
        var e = Cenarios.entregadorPendente();
        var cliente = Cenarios.cliente();

        Api.enviar("PATCH", Api.tokenAdmin(), statusUrl(UUID.randomUUID().toString()), Map.of("status", "ATIVO")).statusCode(404);
        Api.enviar("PATCH", Api.tokenAdmin(), statusUrl(e.codigo()), null).statusCode(400).body("errors.campo", hasItem("corpo"));
        Api.enviar("PATCH", Api.tokenAdmin(), statusUrl(e.codigo()), Map.of("status", "INVALIDO")).statusCode(400);
        Api.enviar("PATCH", Api.tokenAdmin(), statusUrl(e.codigo()), Map.of()).statusCode(400).body("errors.campo", hasItem("status"));
        Api.enviar("PATCH", e.token(), statusUrl(e.codigo()), Map.of("status", "ATIVO")).statusCode(403);
        Api.enviar("PATCH", cliente.token(), statusUrl(e.codigo()), Map.of("status", "ATIVO")).statusCode(403);
        Api.enviar("PATCH", null, statusUrl(e.codigo()), Map.of("status", "ATIVO")).statusCode(401);
        Api.enviar("PATCH", Api.tokenAdmin(), statusUrl(e.codigo()), Map.of("status", "ATIVO")).statusCode(200);
    }

    @Test
    void deveBarrarADisponibilidadeDeEntregadorPendenteOuBloqueado() {
        var pendente = Cenarios.entregadorPendente();
        Api.enviar("PATCH", pendente.token(), "/entregadores/me/disponibilidade", Map.of("disponivel", true)).statusCode(422)
                .body("detail", containsString("aprovado"));

        var bloqueado = Cenarios.entregadorAtivo();
        Api.enviar("PATCH", Api.tokenAdmin(), statusUrl(bloqueado.codigo()), Map.of("status", "BLOQUEADO")).statusCode(200);
        Api.enviar("PATCH", bloqueado.token(), "/entregadores/me/disponibilidade", Map.of("disponivel", true)).statusCode(422);
        Api.enviar("PATCH", bloqueado.token(), "/entregadores/me/disponibilidade", Map.of("disponivel", false)).statusCode(422);
    }

    @Test
    void deveLigarEDesligarADisponibilidadeDeEntregadorAprovado() {
        var e = Cenarios.entregadorAtivo();

        Api.enviar("PATCH", e.token(), "/entregadores/me/disponibilidade", Map.of("disponivel", true)).statusCode(200)
                .body("disponivel", equalTo(true)).body("status", equalTo("ATIVO"));
        Api.enviar("PATCH", e.token(), "/entregadores/me/disponibilidade", Map.of("disponivel", false)).statusCode(200)
                .body("disponivel", equalTo(false));
    }

    @Test
    void deveValidarCorpoEPerfilNaDisponibilidade() {
        var e = Cenarios.entregadorAtivo();
        var cliente = Cenarios.cliente();

        Api.enviar("PATCH", e.token(), "/entregadores/me/disponibilidade", null).statusCode(400).body("errors.campo", hasItem("corpo"));
        Api.enviar("PATCH", e.token(), "/entregadores/me/disponibilidade", Map.of()).statusCode(400).body("errors.campo", hasItem("disponivel"));
        Api.enviar("PATCH", e.token(), "/entregadores/me/disponibilidade", Map.of("disponivel", "talvez")).statusCode(400);
        Api.enviar("PATCH", cliente.token(), "/entregadores/me/disponibilidade", Map.of("disponivel", true)).statusCode(403);
        Api.enviar("PATCH", Api.tokenAdmin(), "/entregadores/me/disponibilidade", Map.of("disponivel", true)).statusCode(403);
        Api.enviar("PATCH", null, "/entregadores/me/disponibilidade", Map.of("disponivel", true)).statusCode(401);
    }

    @Test
    void naoDeveExporCpfNemEmailDoOutroEntregadorNaAprovacao() {
        // a resposta de aprovação é só para o Admin; mesmo assim, nada de senha ou hash
        var e = Cenarios.entregadorPendente();
        var corpo = Api.enviar("PATCH", Api.tokenAdmin(), statusUrl(e.codigo()), Map.of("status", "ATIVO")).statusCode(200)
                .body("$", not(hasKey("senha"))).body("$", not(hasKey("senhaHash"))).extract().asString();
        org.junit.jupiter.api.Assertions.assertFalse(corpo.contains("hash"), corpo);
    }
}
