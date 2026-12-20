package br.com.juliherms;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;

import br.com.juliherms.support.Api;
import io.quarkus.test.junit.QuarkusTest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

@QuarkusTest
class CardapioApiTest {

    @Test
    void deveConsultarOProprioRestauranteComStatus() {
        var r = Api.restaurantePendente();
        Api.get(r.token(), "/restaurantes/me").statusCode(200)
                .body("codigo", equalTo(r.codigo())).body("status", equalTo("PENDENTE_APROVACAO"));
    }

    @Test
    void devePermitirMontarOCardapioComORestaurantePendente() {
        var r = Api.restaurantePendente();
        String categoria = Api.criarCategoria(r, "Pizzas", 1);
        Api.criarProduto(r, "Margherita", "42.00", categoria, null);
    }

    @Test
    void deveImpedirAbrirPendenteMasPermitirFechar() {
        var r = Api.restaurantePendente();
        Api.enviar("PATCH", r.token(), "/restaurantes/me/abertura", Map.of("aberto", true)).statusCode(422);
        Api.enviar("PATCH", r.token(), "/restaurantes/me/abertura", Map.of("aberto", false))
                .statusCode(200).body("aberto", equalTo(false));
    }

    @Test
    void deveAbrirORestauranteAtivo() {
        var r = Api.restauranteAtivo();
        Api.enviar("PATCH", r.token(), "/restaurantes/me/abertura", Map.of("aberto", true))
                .statusCode(200).body("aberto", equalTo(true));
    }

    @Test
    void devePermitirQueODonoBloqueadoContinueEditandoOCardapioSemAparecerNoPublico() {
        var r = Api.restauranteAtivo();
        String c = Api.criarCategoria(r, "Pizzas", 1);
        Api.mudarStatus(r.codigo(), "BLOQUEADO");

        String p = Api.criarProduto(r, "Margherita", "42.00", c, null);
        Api.enviar("PUT", r.token(), "/restaurantes/me/produtos/" + p, Api.produto("Margherita", "44.00", c, null))
                .statusCode(200).body("preco", equalTo(44.0f));
        Api.get(null, "/restaurantes/" + r.codigo() + "/cardapio").statusCode(404);
    }

    @Test
    void deveExigirOCampoAbertoNaAbertura() {
        var r = Api.restauranteAtivo();
        Api.enviar("PATCH", r.token(), "/restaurantes/me/abertura", Map.of()).statusCode(400)
                .body("errors.campo", hasItem("aberto"));
    }

    @Test
    void deveAceitarOrdemRepetidaEDesempatarPorNome() {
        var r = Api.restaurantePendente();
        Api.criarCategoria(r, "Beta", 1);
        Api.criarCategoria(r, "alfa", 1);
        Api.criarCategoria(r, "Zero", 0);
        Api.criarCategoria(r, "Sem ordem", null);

        Api.get(r.token(), "/restaurantes/me/categorias").statusCode(200)
                .body("nome", contains("Zero", "alfa", "Beta", "Sem ordem"));
    }

    @Test
    void deveRejeitarOrdemNegativaENomeVazioNaCategoria() {
        var r = Api.restaurantePendente();
        Api.enviar("POST", r.token(), "/restaurantes/me/categorias", Map.of("nome", "X", "ordemExibicao", -1))
                .statusCode(400).body("errors.campo", hasItem("ordemExibicao"));
        Api.enviar("POST", r.token(), "/restaurantes/me/categorias", Map.of("nome", " "))
                .statusCode(400).body("errors.campo", hasItem("nome"));
    }

    @Test
    void deveRejeitarCategoriaComNomeRepetidoSemDiferenciarCaixa() {
        var r = Api.restaurantePendente();
        Api.criarCategoria(r, "Bebidas", 1);
        Api.enviar("POST", r.token(), "/restaurantes/me/categorias", Map.of("nome", "bebidas")).statusCode(409);
    }

    @Test
    void deveAtualizarCategoria() {
        var r = Api.restaurantePendente();
        String c = Api.criarCategoria(r, "Bebidas", 1);
        Api.enviar("PUT", r.token(), "/restaurantes/me/categorias/" + c, Map.of("nome", "Bebidas geladas", "ordemExibicao", 5))
                .statusCode(200).body("nome", equalTo("Bebidas geladas")).body("ordemExibicao", equalTo(5));
    }

    @Test
    void deveRejeitarPrecoZeroOuAcimaDoLimite() {
        var r = Api.restaurantePendente();
        String c = Api.criarCategoria(r, "Pizzas", 1);
        for (String preco : List.of("0", "0.00", "-5.00", "100000000.00")) {
            Api.enviar("POST", r.token(), "/restaurantes/me/produtos", Api.produto("P " + preco, preco, c, null))
                    .statusCode(400).body("errors.campo", hasItem("preco"));
        }
        Api.criarProduto(r, "Limite", "99999999.99", c, null);
    }

    @Test
    void deveRejeitarProdutoComNomeRepetidoNaCategoriaSemDiferenciarCaixa() {
        var r = Api.restaurantePendente();
        String c = Api.criarCategoria(r, "Pizzas", 1);
        Api.criarProduto(r, "Pizza", "10.00", c, null);
        Api.enviar("POST", r.token(), "/restaurantes/me/produtos", Api.produto("pizza", "11.00", c, null)).statusCode(409);
    }

    @Test
    void deveAceitarMesmoNomeDeProdutoEmOutraCategoria() {
        var r = Api.restaurantePendente();
        String c1 = Api.criarCategoria(r, "Pizzas", 1);
        String c2 = Api.criarCategoria(r, "Promoções", 2);
        Api.criarProduto(r, "Margherita", "10.00", c1, null);
        Api.criarProduto(r, "Margherita", "9.00", c2, null);
    }

    @Test
    void deveCriarProdutoDisponivelPorPadraoEListarInclusiveIndisponiveis() {
        var r = Api.restaurantePendente();
        String c = Api.criarCategoria(r, "Pizzas", 1);
        Api.criarProduto(r, "Ativo", "10.00", c, null);
        Api.criarProduto(r, "Pausado", "12.50", c, false);

        Api.get(r.token(), "/restaurantes/me/produtos").statusCode(200)
                .body("totalElements", equalTo(2)).body("page", equalTo(0)).body("size", equalTo(20))
                .body("content.nome", contains("Ativo", "Pausado"))
                .body("content.disponivel", contains(true, false))
                .body("content.preco", contains(10.0f, 12.5f));
    }

    @Test
    void deveFiltrarProdutosPorCategoriaEPaginar() {
        var r = Api.restaurantePendente();
        String c1 = Api.criarCategoria(r, "A", 1);
        String c2 = Api.criarCategoria(r, "B", 2);
        Api.criarProduto(r, "A1", "1.00", c1, null);
        Api.criarProduto(r, "A2", "2.00", c1, null);
        Api.criarProduto(r, "B1", "3.00", c2, null);

        Api.get(r.token(), "/restaurantes/me/produtos?categoria=" + c2).statusCode(200)
                .body("content.nome", contains("B1")).body("totalElements", equalTo(1));
        Api.get(r.token(), "/restaurantes/me/produtos?size=2&page=1").statusCode(200)
                .body("content", hasSize(1)).body("totalElements", equalTo(3));
        Api.get(r.token(), "/restaurantes/me/produtos?size=500").statusCode(400);
    }

    @Test
    void deveAtualizarProdutoMoverDeCategoriaEManterDisponibilidadeQuandoOmitida() {
        var r = Api.restaurantePendente();
        String c1 = Api.criarCategoria(r, "A", 1);
        String c2 = Api.criarCategoria(r, "B", 2);
        String p = Api.criarProduto(r, "Item", "10.00", c1, false);

        Api.enviar("PUT", r.token(), "/restaurantes/me/produtos/" + p, Api.produto("Item novo", "15.90", c2, null))
                .statusCode(200)
                .body("nome", equalTo("Item novo")).body("preco", equalTo(15.9f))
                .body("categoriaCodigo", equalTo(c2)).body("disponivel", equalTo(false));

        Api.enviar("PUT", r.token(), "/restaurantes/me/produtos/" + p, Api.produto("Item novo", "15.90", c2, true))
                .statusCode(200).body("disponivel", equalTo(true));
    }

    @Test
    void deveRejeitarRenomearProdutoParaNomeJaUsadoNaCategoria() {
        var r = Api.restaurantePendente();
        String c = Api.criarCategoria(r, "A", 1);
        Api.criarProduto(r, "Um", "1.00", c, null);
        String dois = Api.criarProduto(r, "Dois", "2.00", c, null);
        Api.enviar("PUT", r.token(), "/restaurantes/me/produtos/" + dois, Api.produto("UM", "2.00", c, null)).statusCode(409);
        // manter o próprio nome (outra caixa) não é conflito consigo mesmo
        Api.enviar("PUT", r.token(), "/restaurantes/me/produtos/" + dois, Api.produto("DOIS", "2.00", c, null)).statusCode(200);
    }

    @Test
    void deveApagarCategoriaSomenteQuandoVazia() {
        var r = Api.restaurantePendente();
        String c = Api.criarCategoria(r, "Pizzas", 1);
        String p = Api.criarProduto(r, "Margherita", "42.00", c, null);

        Api.enviar("DELETE", r.token(), "/restaurantes/me/categorias/" + c, null).statusCode(422);
        Api.enviar("DELETE", r.token(), "/restaurantes/me/produtos/" + p, null).statusCode(204);
        Api.enviar("DELETE", r.token(), "/restaurantes/me/categorias/" + c, null).statusCode(204);
        Api.get(r.token(), "/restaurantes/me/categorias").statusCode(200).body("$", hasSize(0));
    }

    @Test
    void deveIsolarOsDonosRetornando404ParaRecursosDeOutroRestaurante() {
        var a = Api.restaurantePendente();
        var b = Api.restaurantePendente();
        String categoriaB = Api.criarCategoria(b, "Pizzas", 1);
        String produtoB = Api.criarProduto(b, "Margherita", "42.00", categoriaB, null);

        Api.enviar("PUT", a.token(), "/restaurantes/me/categorias/" + categoriaB, Map.of("nome", "Invadida")).statusCode(404);
        Api.enviar("DELETE", a.token(), "/restaurantes/me/categorias/" + categoriaB, null).statusCode(404);
        Api.enviar("PUT", a.token(), "/restaurantes/me/produtos/" + produtoB,
                Api.produto("Invadido", "1.00", Api.criarCategoria(a, "Minha", 1), null)).statusCode(404);
        Api.enviar("DELETE", a.token(), "/restaurantes/me/produtos/" + produtoB, null).statusCode(404);
        // criar produto na categoria do outro restaurante
        Api.enviar("POST", a.token(), "/restaurantes/me/produtos", Api.produto("X", "1.00", categoriaB, null)).statusCode(404);
        // e o recurso de B continua intacto
        Api.get(b.token(), "/restaurantes/me/categorias").statusCode(200).body("nome", contains("Pizzas"));
    }

    @Test
    void deveExigirAutenticacaoEPerfilRestauranteNosEndpointsDoDono() {
        Api.get(null, "/restaurantes/me").statusCode(401);
        Api.get(null, "/restaurantes/me/categorias").statusCode(401);
        String cliente = Api.cadastrarClienteELogar();
        Api.get(cliente, "/restaurantes/me").statusCode(403);
        Api.get(cliente, "/restaurantes/me/categorias").statusCode(403);
        Api.get(cliente, "/restaurantes/me/produtos").statusCode(403);
        Api.enviar("PATCH", cliente, "/restaurantes/me/abertura", Map.of("aberto", false)).statusCode(403);
    }

    @Test
    void deveAceitarApenasUmProdutoQuandoDoisChegamJuntosComOMesmoNome() throws Exception {
        var r = Api.restaurantePendente();
        String c = Api.criarCategoria(r, "Pizzas", 1);
        var largada = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        List<Future<Integer>> resultados = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            resultados.add(executor.submit(() -> {
                largada.await();
                return Api.enviar("POST", r.token(), "/restaurantes/me/produtos",
                        Api.produto("Duplicada", "10.00", c, null)).extract().statusCode();
            }));
        }
        largada.countDown();
        List<Integer> status = new ArrayList<>();
        for (var f : resultados) {
            status.add(f.get());
        }
        executor.shutdown();
        assertEquals(1, status.stream().filter(s -> s == 201).count(), "status: " + status);
        assertEquals(1, status.stream().filter(s -> s == 409).count(), "status: " + status);
        Api.get(r.token(), "/restaurantes/me/produtos").body("content.nome", containsInAnyOrder("Duplicada"));
    }
}
