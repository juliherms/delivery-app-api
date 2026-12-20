package br.com.juliherms;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;

import br.com.juliherms.support.Api;
import br.com.juliherms.support.Cenarios;
import br.com.juliherms.support.Dados;
import io.quarkus.test.junit.QuarkusTest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

@QuarkusTest
class PedidoApiTest {

    @Test
    void deveCriarPedidoEmDinheiroConfirmadoComTotalCalculado() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();

        Api.enviar("POST", cli.token(), "/pedidos", Cenarios.pedido(loja)).statusCode(201)
                .header("Location", containsString("/api/v1/pedidos/"))
                .header("Location", not(containsString("/api/v1/api/v1")))
                .body("status", equalTo("CONFIRMADO"))
                .body("restaurante.codigo", equalTo(loja.dono().codigo()))
                .body("itens", hasSize(2))
                .body("itens[0].nomeProduto", equalTo("Margherita"))
                .body("itens[0].precoUnitario", equalTo(42.0f))
                .body("itens[0].quantidade", equalTo(2))
                .body("itens[0].observacao", equalTo("sem cebola"))
                .body("itens[0].subtotal", equalTo(84.0f))
                .body("itens[1].subtotal", equalTo(24.9f))
                .body("subtotal", equalTo(108.9f))
                .body("taxaEntrega", equalTo(7.5f))
                .body("total", equalTo(116.4f))
                .body("pagamento.forma", equalTo("DINHEIRO"))
                .body("pagamento.status", equalTo("PENDENTE"))
                .body("pagamento.valor", equalTo(116.4f))
                .body("$", not(hasKey("cliente")));
    }

    @Test
    void deveUsarOEnderecoDoCadastroQuandoOmitido() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        Api.enviar("POST", cli.token(), "/pedidos", Cenarios.pedido(loja)).statusCode(201)
                .body("enderecoEntrega.logradouro", equalTo("Rua das Flores"))
                .body("enderecoEntrega.cidade", equalTo("São Paulo"))
                .body("enderecoEntrega.cep", equalTo("01001000"));
    }

    @Test
    void deveUsarOEnderecoInformadoSemAlterarOCadastro() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var endereco = Dados.endereco();
        endereco.put("logradouro", "Avenida do Trabalho");
        endereco.put("cep", "04538-132");
        var corpo = Cenarios.pedido(loja);
        corpo.put("enderecoEntrega", endereco);

        Api.enviar("POST", cli.token(), "/pedidos", corpo).statusCode(201)
                .body("enderecoEntrega.logradouro", equalTo("Avenida do Trabalho"))
                .body("enderecoEntrega.cep", equalTo("04538132"));
        Api.get(cli.token(), "/clientes/me").statusCode(200)
                .body("enderecos", hasSize(1)).body("enderecos[0].logradouro", equalTo("Rua das Flores"));
    }

    @Test
    void deveRejeitarEnderecoInvalidoNoPedido() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var endereco = Dados.endereco();
        endereco.put("cep", "123");
        var corpo = Cenarios.pedido(loja);
        corpo.put("enderecoEntrega", endereco);
        Api.enviar("POST", cli.token(), "/pedidos", corpo).statusCode(400)
                .body("errors.campo", hasItem("enderecoEntrega.cep"));
    }

    @Test
    void deveIgnorarOPrecoEnviadoNoCorpoELerDoCadastro() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var item = Cenarios.item(loja.margherita(), 1, null);
        item.put("precoUnitario", "0.01");
        item.put("preco", 0.01);
        var corpo = Cenarios.pedido(loja.dono().codigo(), "DINHEIRO", List.of(item));
        corpo.put("total", "0.01");

        Api.enviar("POST", cli.token(), "/pedidos", corpo).statusCode(201)
                .body("itens[0].precoUnitario", equalTo(42.0f)).body("total", equalTo(49.5f));
    }

    @Test
    void deveRetornar422ComRestauranteFechado() {
        var loja = Cenarios.loja();
        Api.enviar("PATCH", loja.dono().token(), "/restaurantes/me/abertura", Map.of("aberto", false)).statusCode(200);
        Api.enviar("POST", Cenarios.cliente().token(), "/pedidos", Cenarios.pedido(loja)).statusCode(422)
                .contentType("application/problem+json");
    }

    @Test
    void deveRetornar404ComRestaurantePendenteBloqueadoOuInexistente() {
        var cli = Cenarios.cliente();
        var loja = Cenarios.loja();
        var pendente = Api.restaurantePendente();
        var bloqueado = Cenarios.loja();
        Api.mudarStatus(bloqueado.dono().codigo(), "BLOQUEADO");

        for (String restaurante : List.of(pendente.codigo(), bloqueado.dono().codigo(), Api.uuid().toString())) {
            Api.enviar("POST", cli.token(), "/pedidos",
                    Cenarios.pedido(restaurante, "DINHEIRO", List.of(Cenarios.item(loja.margherita(), 1, null))))
                    .statusCode(404);
        }
    }

    @Test
    void deveRejeitarOPedidoInteiroSemGravarNadaQuandoUmItemEstaIndisponivel() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pausado = Api.criarProduto(loja.dono(), "Pausado", "9.00", loja.categoria(), false);
        var corpo = Cenarios.pedido(loja.dono().codigo(), "DINHEIRO", List.of(
                Cenarios.item(loja.margherita(), 1, null), Cenarios.item(loja.suco(), 1, null),
                Cenarios.item(pausado, 1, null), Cenarios.item(
                        Api.criarProduto(loja.dono(), "Outro", "5.00", loja.categoria(), null), 1, null)));

        Api.enviar("POST", cli.token(), "/pedidos", corpo).statusCode(422)
                .body("detail", containsString(pausado));

        Api.get(cli.token(), "/pedidos").statusCode(200).body("totalElements", equalTo(0));
        Api.get(loja.dono().token(), "/restaurantes/me/pedidos").statusCode(200).body("totalElements", equalTo(0));
    }

    @Test
    void deveRetornar422ComProdutoDeOutroRestaurante() {
        var a = Cenarios.loja();
        var b = Cenarios.loja();
        var cli = Cenarios.cliente();
        var corpo = Cenarios.pedido(a.dono().codigo(), "DINHEIRO", List.of(
                Cenarios.item(a.margherita(), 1, null), Cenarios.item(b.margherita(), 1, null)));
        Api.enviar("POST", cli.token(), "/pedidos", corpo).statusCode(422);
        Api.get(cli.token(), "/pedidos").body("totalElements", equalTo(0));
    }

    @Test
    void deveRetornar404ComProdutoInexistente() {
        var loja = Cenarios.loja();
        Api.enviar("POST", Cenarios.cliente().token(), "/pedidos", Cenarios.pedido(loja.dono().codigo(), "DINHEIRO",
                List.of(Cenarios.item(loja.margherita(), 1, null), Cenarios.item(Api.uuid().toString(), 1, null))))
                .statusCode(404);
    }

    @Test
    void deveRejeitarOMesmoProdutoEmDuasLinhasSemSomar() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        Api.enviar("POST", cli.token(), "/pedidos", Cenarios.pedido(loja.dono().codigo(), "DINHEIRO",
                List.of(Cenarios.item(loja.margherita(), 2, null), Cenarios.item(loja.margherita(), 1, null))))
                .statusCode(400).contentType("application/problem+json")
                .body("errors.campo", hasItem("itens"));
        Api.get(cli.token(), "/pedidos").body("totalElements", equalTo(0));
    }

    @Test
    void deveValidarLimitesDeQuantidadeItensEObservacao() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String r = loja.dono().codigo();

        Api.enviar("POST", cli.token(), "/pedidos", Cenarios.pedido(r, "DINHEIRO", List.of(Cenarios.item(loja.margherita(), 0, null))))
                .statusCode(400).body("errors.campo", hasItem("itens.quantidade"));
        Api.enviar("POST", cli.token(), "/pedidos", Cenarios.pedido(r, "DINHEIRO", List.of(Cenarios.item(loja.margherita(), 21, null))))
                .statusCode(400);
        Api.enviar("POST", cli.token(), "/pedidos", Cenarios.pedido(r, "DINHEIRO", List.of()))
                .statusCode(400).body("errors.campo", hasItem("itens"));
        Api.enviar("POST", cli.token(), "/pedidos", Cenarios.pedido(r, "DINHEIRO",
                List.of(Cenarios.item(loja.margherita(), 1, "x".repeat(201))))).statusCode(400);

        var trintaEUm = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < 31; i++) {
            trintaEUm.add(Cenarios.item(Api.uuid().toString(), 1, null));
        }
        Api.enviar("POST", cli.token(), "/pedidos", Cenarios.pedido(r, "DINHEIRO", trintaEUm))
                .statusCode(400).body("errors.campo", hasItem("itens"));

        // exatamente 20 e 20 unidades são aceitos
        Api.enviar("POST", cli.token(), "/pedidos", Cenarios.pedido(r, "DINHEIRO", List.of(Cenarios.item(loja.suco(), 20, "x".repeat(200)))))
                .statusCode(201).body("total", equalTo(173.5f));
    }

    @Test
    void deveAceitarTrintaItensDiferentes() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var itens = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < 30; i++) {
            itens.add(Cenarios.item(Api.criarProduto(loja.dono(), "Item " + i, "1.00", loja.categoria(), null), 1, null));
        }
        Api.enviar("POST", cli.token(), "/pedidos", Cenarios.pedido(loja.dono().codigo(), "DINHEIRO", itens))
                .statusCode(201).body("itens", hasSize(30)).body("total", equalTo(37.5f));
    }

    @Test
    void deveExigirCamposObrigatoriosEFormaDePagamentoValida() {
        var cli = Cenarios.cliente();
        Api.enviar("POST", cli.token(), "/pedidos", Map.of()).statusCode(400)
                .body("errors.campo", hasItem("restauranteCodigo"))
                .body("errors.campo", hasItem("formaPagamento"))
                .body("errors.campo", hasItem("itens"));
    }

    @Test
    void deveRetornar422ParaPixECartaoAteAFatia4() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        for (String forma : List.of("PIX", "CARTAO_CREDITO")) {
            Api.enviar("POST", cli.token(), "/pedidos", Cenarios.pedido(loja.dono().codigo(), forma,
                    List.of(Cenarios.item(loja.margherita(), 1, null)))).statusCode(422)
                    .body("detail", containsString("ainda não disponível"));
        }
        Api.get(cli.token(), "/pedidos").body("totalElements", equalTo(0));
    }

    @Test
    void deveValidarOTrocoContraOTotal() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var menor = Cenarios.pedido(loja);
        menor.put("trocoPara", "116.39");
        Api.enviar("POST", cli.token(), "/pedidos", menor).statusCode(422);

        var igual = Cenarios.pedido(loja);
        igual.put("trocoPara", "116.40");
        Api.enviar("POST", cli.token(), "/pedidos", igual).statusCode(201)
                .body("pagamento.trocoPara", equalTo(116.4f));

        var maior = Cenarios.pedido(loja);
        maior.put("trocoPara", "200.00");
        Api.enviar("POST", cli.token(), "/pedidos", maior).statusCode(201).body("pagamento.trocoPara", equalTo(200.0f));

        var zero = Cenarios.pedido(loja);
        zero.put("trocoPara", "0");
        Api.enviar("POST", cli.token(), "/pedidos", zero).statusCode(400).body("errors.campo", hasItem("trocoPara"));

        // o pedido recusado por troco não deixa nada gravado: só os dois aceitos existem
        Api.get(cli.token(), "/pedidos").body("totalElements", equalTo(2));
    }

    @Test
    void deveExigirAutenticacaoEPerfilClienteParaPedir() {
        var loja = Cenarios.loja();
        Api.post("/pedidos", Cenarios.pedido(loja)).statusCode(401);
        Api.enviar("POST", loja.dono().token(), "/pedidos", Cenarios.pedido(loja)).statusCode(403);
        Api.enviar("POST", Api.tokenAdmin(), "/pedidos", Cenarios.pedido(loja)).statusCode(403);
    }

    @Test
    void deveManterOPrecoEOTotalQuandoOProdutoMudaDepoisDoPedido() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, loja);

        Api.enviar("PUT", loja.dono().token(), "/restaurantes/me/produtos/" + loja.margherita(),
                Api.produto("Margherita Premium", "50.00", loja.categoria(), null)).statusCode(200);

        Api.get(cli.token(), "/pedidos/" + pedido).statusCode(200)
                .body("itens[0].nomeProduto", equalTo("Margherita"))
                .body("itens[0].precoUnitario", equalTo(42.0f))
                .body("total", equalTo(116.4f));
    }

    @Test
    void deveManterOPedidoQuandoOProdutoVendidoEApagado() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, loja);

        Api.enviar("DELETE", loja.dono().token(), "/restaurantes/me/produtos/" + loja.margherita(), null).statusCode(204);

        Api.get(cli.token(), "/pedidos/" + pedido).statusCode(200)
                .body("itens", hasSize(2)).body("itens[0].nomeProduto", equalTo("Margherita"))
                .body("itens[0].precoUnitario", equalTo(42.0f)).body("total", equalTo(116.4f));
    }

    @Test
    void deveGuardarATaxaDeEntregaDoMomentoDoPedido() {
        // a taxa de entrega é copiada para o pedido (snapshot), como nome e preço
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, loja);
        Api.get(cli.token(), "/pedidos/" + pedido).body("taxaEntrega", equalTo(7.5f)).body("total", equalTo(116.4f));
    }
}
