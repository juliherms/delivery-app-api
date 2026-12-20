package br.com.juliherms;

import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.juliherms.support.Api;
import io.quarkus.test.junit.QuarkusTest;
import java.util.Map;
import org.junit.jupiter.api.Test;

@QuarkusTest
class AdminRestauranteApiTest {

    /** Percorre as páginas da listagem do Admin até achar o código. */
    private static boolean listagemContem(String status, String codigo) {
        for (int pagina = 0; pagina < 200; pagina++) {
            var r = Api.get(Api.tokenAdmin(), "/admin/restaurantes?status=" + status + "&size=100&page=" + pagina)
                    .statusCode(200).extract();
            java.util.List<String> codigos = r.path("content.codigo");
            java.util.List<String> statuses = r.path("content.status");
            for (String s : statuses) {
                if (!s.equals(status)) {
                    throw new AssertionError("Listagem filtrada por " + status + " trouxe " + s);
                }
            }
            if (codigos.contains(codigo)) {
                return true;
            }
            if (codigos.size() < 100) {
                return false;
            }
        }
        return false;
    }

    @Test
    void deveListarRestaurantesPendentesParaOAdmin() {
        var pendente = Api.restaurantePendente();
        var ativo = Api.restauranteAtivo();
        assertTrue(listagemContem("PENDENTE_APROVACAO", pendente.codigo()));
        assertTrue(!listagemContem("PENDENTE_APROVACAO", ativo.codigo()));
    }

    @Test
    void deveAprovarRestaurantePendente() {
        var r = Api.restaurantePendente();
        Api.enviar("PATCH", Api.tokenAdmin(), "/admin/restaurantes/" + r.codigo() + "/status", Map.of("status", "ATIVO"))
                .statusCode(200).body("status", equalTo("ATIVO"));
    }

    @Test
    void deveReprovarRestaurantePendente() {
        var r = Api.restaurantePendente();
        Api.enviar("PATCH", Api.tokenAdmin(), "/admin/restaurantes/" + r.codigo() + "/status", Map.of("status", "BLOQUEADO"))
                .statusCode(200).body("status", equalTo("BLOQUEADO"));
    }

    @Test
    void deveRejeitarMudarParaOMesmoStatusCom409() {
        var r = Api.restauranteAtivo();
        Api.enviar("PATCH", Api.tokenAdmin(), "/admin/restaurantes/" + r.codigo() + "/status", Map.of("status", "ATIVO"))
                .statusCode(409).contentType("application/problem+json");
    }

    @Test
    void deveRejeitarVoltarParaPendenteCom409() {
        var r = Api.restauranteAtivo();
        Api.enviar("PATCH", Api.tokenAdmin(), "/admin/restaurantes/" + r.codigo() + "/status",
                Map.of("status", "PENDENTE_APROVACAO")).statusCode(409);
    }

    @Test
    void deveRetornar404ParaRestauranteInexistente() {
        Api.enviar("PATCH", Api.tokenAdmin(), "/admin/restaurantes/" + Api.uuid() + "/status", Map.of("status", "ATIVO"))
                .statusCode(404);
    }

    @Test
    void deveExigirStatusNoCorpo() {
        var r = Api.restaurantePendente();
        Api.enviar("PATCH", Api.tokenAdmin(), "/admin/restaurantes/" + r.codigo() + "/status", Map.of())
                .statusCode(400).body("errors.campo", hasItem("status"));
    }

    @Test
    void deveNegarOsEndpointsDeAdminParaOutrosPerfisESemToken() {
        var dono = Api.restauranteAtivo();
        Api.get(dono.token(), "/admin/restaurantes").statusCode(403);
        Api.enviar("PATCH", dono.token(), "/admin/restaurantes/" + dono.codigo() + "/status", Map.of("status", "BLOQUEADO"))
                .statusCode(403);
        Api.get(Api.cadastrarClienteELogar(), "/admin/restaurantes").statusCode(403);
        Api.get(null, "/admin/restaurantes").statusCode(401);
    }

    @Test
    void deveFecharORestauranteAbertoAoBloquear() {
        var r = Api.restauranteAtivo();
        Api.enviar("PATCH", r.token(), "/restaurantes/me/abertura", Map.of("aberto", true))
                .statusCode(200).body("aberto", equalTo(true));

        Api.mudarStatus(r.codigo(), "BLOQUEADO");

        Api.get(r.token(), "/restaurantes/me").statusCode(200)
                .body("status", equalTo("BLOQUEADO")).body("aberto", equalTo(false));
    }

    @Test
    void deveImpedirDonoBloqueadoDeAbrir() {
        var r = Api.restauranteAtivo();
        Api.mudarStatus(r.codigo(), "BLOQUEADO");
        Api.enviar("PATCH", r.token(), "/restaurantes/me/abertura", Map.of("aberto", true)).statusCode(422);
    }

    @Test
    void naoDeveReabrirSozinhoQuandoOAdminReativa() {
        var r = Api.restauranteAtivo();
        Api.enviar("PATCH", r.token(), "/restaurantes/me/abertura", Map.of("aberto", true)).statusCode(200);
        Api.mudarStatus(r.codigo(), "BLOQUEADO");
        Api.mudarStatus(r.codigo(), "ATIVO");

        Api.get(r.token(), "/restaurantes/me").statusCode(200)
                .body("status", equalTo("ATIVO")).body("aberto", equalTo(false));
    }

    @Test
    void deveLimitarOTamanhoDaPaginaDaListagemDoAdmin() {
        Api.get(Api.tokenAdmin(), "/admin/restaurantes?size=500").statusCode(400)
                .body("errors.campo", hasItem("size"));
    }
}
