package br.com.juliherms;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;

import br.com.juliherms.support.Api;
import br.com.juliherms.support.Dados;
import io.quarkus.test.junit.QuarkusTest;
import java.util.Map;
import org.junit.jupiter.api.Test;

@QuarkusTest
class ListagemPublicaApiTest {

    @Test
    void deveListarSoRestaurantesAtivosInclusiveFechadosOrdenadosPorNome() {
        String m = Dados.marca();
        var zeta = Api.restauranteAtivo(m + " Zeta", "São Paulo");
        var alfa = Api.restauranteAtivo(m + " Alfa", "São Paulo");
        Api.enviar("PATCH", alfa.token(), "/restaurantes/me/abertura", Map.of("aberto", true)).statusCode(200);
        Api.restaurantePendente(m + " Pendente", "São Paulo");
        var bloqueado = Api.restauranteAtivo(m + " Bloqueado", "São Paulo");
        Api.mudarStatus(bloqueado.codigo(), "BLOQUEADO");

        Api.get(null, "/restaurantes?nome=" + m).statusCode(200)
                .body("content.nome", contains(m + " Alfa", m + " Zeta"))
                .body("content.aberto", contains(true, false))
                .body("content.codigo", contains(alfa.codigo(), zeta.codigo()))
                .body("page", equalTo(0)).body("size", equalTo(20)).body("totalElements", equalTo(2))
                .body("content[0].cidade", equalTo("São Paulo")).body("content[0].uf", equalTo("SP"))
                .body("content[0].taxaEntrega", equalTo(7.5f))
                .body("content[0]", not(org.hamcrest.Matchers.hasKey("emailResponsavel")));
    }

    @Test
    void deveBuscarSemDiferenciarCaixaNemAcento() {
        String m = Dados.marca();
        Api.restauranteAtivo("Açaí " + m, "São Paulo");
        Api.restauranteAtivo("Pizzaria Boa " + m, "Campinas");

        Api.get(null, "/restaurantes?nome=ACAI " + m).statusCode(200).body("content.nome", contains("Açaí " + m));
        Api.get(null, "/restaurantes?nome=PIZZARIA BOA " + m).statusCode(200).body("content.nome", contains("Pizzaria Boa " + m));
        Api.get(null, "/restaurantes?nome=" + m + "&cidade=sao paulo").statusCode(200)
                .body("content.nome", contains("Açaí " + m));
        Api.get(null, "/restaurantes?nome=" + m + "&cidade=CAMPINAS").statusCode(200)
                .body("content.nome", contains("Pizzaria Boa " + m));
    }

    @Test
    void deveTratarCuringasDoLikeComoTextoLiteral() {
        String m = Dados.marca();
        Api.restauranteAtivo("Pizzaria " + m, "São Paulo");
        Api.get(null, "/restaurantes?nome=%25" + m).statusCode(200).body("content", empty());
        Api.get(null, "/restaurantes?nome=Pizz_ria " + m).statusCode(200).body("content", empty());
        Api.get(null, "/restaurantes?nome=Pizzaria " + m).statusCode(200).body("content.size()", equalTo(1));
    }

    @Test
    void devePaginarELimitarOTamanho() {
        String m = Dados.marca();
        for (String s : new String[] {"A", "B", "C"}) {
            Api.restauranteAtivo(m + " " + s, "São Paulo");
        }
        Api.get(null, "/restaurantes?nome=" + m + "&size=2&page=1").statusCode(200)
                .body("content.nome", contains(m + " C")).body("totalElements", equalTo(3))
                .body("size", equalTo(2)).body("page", equalTo(1));

        Api.get(null, "/restaurantes?size=500").statusCode(400).contentType("application/problem+json")
                .body("errors.campo", hasItem("size"));
        Api.get(null, "/restaurantes?size=0").statusCode(400);
        Api.get(null, "/restaurantes?page=-1").statusCode(400).body("errors.campo", hasItem("page"));
        Api.get(null, "/restaurantes?size=100").statusCode(200);
    }

    @Test
    void deveMontarOCardapioAgrupadoOrdenadoSoComProdutosDisponiveis() {
        var r = Api.restauranteAtivo();
        String bebidas = Api.criarCategoria(r, "Bebidas", 2);
        String pizzas = Api.criarCategoria(r, "Pizzas", 0);
        String sobremesas = Api.criarCategoria(r, "Sobremesas", null);
        String pausadas = Api.criarCategoria(r, "Só pausados", 1);
        String empateB = Api.criarCategoria(r, "Entradas B", 3);
        String empateA = Api.criarCategoria(r, "Entradas A", 3);

        Api.criarProduto(r, "Suco", "8.00", bebidas, null);
        Api.criarProduto(r, "Margherita", "42.00", pizzas, null);
        Api.criarProduto(r, "Calabresa", "45.50", pizzas, null);
        Api.criarProduto(r, "Pizza pausada", "50.00", pizzas, false);
        Api.criarProduto(r, "Pudim", "12.00", sobremesas, null);
        Api.criarProduto(r, "Item pausado", "9.00", pausadas, false);
        Api.criarProduto(r, "Bruschetta", "20.00", empateB, null);
        Api.criarProduto(r, "Tábua", "30.00", empateA, null);

        // categoria só com produtos indisponíveis fica fora do público, mas o dono continua vendo
        Api.get(null, "/restaurantes/" + r.codigo() + "/cardapio").statusCode(200)
                .body("restaurante.codigo", equalTo(r.codigo()))
                .body("categorias.nome", contains("Pizzas", "Bebidas", "Entradas A", "Entradas B", "Sobremesas"))
                .body("categorias[0].ordemExibicao", equalTo(0))
                .body("categorias[0].produtos.nome", contains("Calabresa", "Margherita"))
                .body("categorias[0].produtos.preco", contains(45.5f, 42.0f))
                .body("categorias[4].ordemExibicao", org.hamcrest.Matchers.nullValue());
        Api.get(r.token(), "/restaurantes/me/categorias").statusCode(200).body("nome", hasItem("Só pausados"));
    }

    @Test
    void deveRetornar404NoCardapioDeRestauranteNaoAtivoOuInexistente() {
        var pendente = Api.restaurantePendente();
        var bloqueado = Api.restauranteAtivo();
        Api.mudarStatus(bloqueado.codigo(), "BLOQUEADO");

        Api.get(null, "/restaurantes/" + pendente.codigo() + "/cardapio").statusCode(404);
        Api.get(null, "/restaurantes/" + bloqueado.codigo() + "/cardapio").statusCode(404);
        Api.get(null, "/restaurantes/" + Api.uuid() + "/cardapio").statusCode(404);
        Api.get(null, "/restaurantes/nao-e-uuid/cardapio").statusCode(404);
    }

    @Test
    void devePermitirConsultarOCardapioDeRestauranteFechadoEVazio() {
        var r = Api.restauranteAtivo();
        Api.get(null, "/restaurantes/" + r.codigo() + "/cardapio").statusCode(200)
                .body("restaurante.aberto", equalTo(false)).body("categorias", empty());
    }
}
