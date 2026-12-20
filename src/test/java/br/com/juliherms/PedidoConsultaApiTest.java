package br.com.juliherms;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertFalse;

import br.com.juliherms.support.Api;
import br.com.juliherms.support.Cenarios;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

@QuarkusTest
class PedidoConsultaApiTest {

    @Test
    void deveDevolverStatusEHistoricoEmOrdemSemExporIdsNemEmails() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, loja);
        Cenarios.aceitar(loja, pedido);

        String corpo = Api.get(cli.token(), "/pedidos/" + pedido + "/status").statusCode(200)
                .body("codigo", equalTo(pedido)).body("status", equalTo("EM_PREPARO"))
                .body("historico.statusAnterior", contains(nullValue(), equalTo("CONFIRMADO")))
                .body("historico[0]", not(hasKey("statusAnterior")))
                .body("historico[0]", not(hasKey("motivo")))
                .body("historico[0].alteradoEm", org.hamcrest.Matchers.notNullValue())
                .extract().asString();

        assertFalse(corpo.contains(cli.email()), "email do cliente vazou no histórico");
        assertFalse(corpo.contains(loja.dono().email()), "email do dono vazou no histórico");
        assertFalse(corpo.contains("alteradoPorUsuarioId"), "id interno vazou no histórico");
    }

    @Test
    void deveMostrarAoRestauranteNomeETelefoneDoClienteSemCpfNemEmail() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, loja);

        String corpo = Api.get(loja.dono().token(), "/restaurantes/me/pedidos/" + pedido).statusCode(200)
                .body("cliente.nome", equalTo("Ana Cliente")).body("cliente.telefone", equalTo("11999990000"))
                .body("enderecoEntrega.logradouro", equalTo("Rua das Flores"))
                .extract().asString();

        assertFalse(corpo.contains(cli.cpf()), "CPF do cliente vazou para o restaurante");
        assertFalse(corpo.contains(cli.email()), "email do cliente vazou para o restaurante");
    }

    @Test
    void deveListarPedidosDoClienteDoMaisNovoParaOMaisAntigoComFiltroEPaginacao() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String p1 = Cenarios.criar(cli, loja);
        String p2 = Cenarios.criar(cli, loja);
        String p3 = Cenarios.criar(cli, loja);
        Api.enviar("POST", cli.token(), "/pedidos/" + p2 + "/cancelar", Cenarios.motivo("x")).statusCode(200);

        Api.get(cli.token(), "/pedidos").statusCode(200)
                .body("content.codigo", contains(p3, p2, p1)).body("totalElements", equalTo(3))
                .body("page", equalTo(0)).body("size", equalTo(20))
                .body("content[0].restaurante.codigo", equalTo(loja.dono().codigo()))
                .body("content[0]", not(hasKey("clienteNome")))
                .body("content[0].total", equalTo(116.4f));
        Api.get(cli.token(), "/pedidos?status=CANCELADO&size=20").body("content.codigo", contains(p2));
        Api.get(cli.token(), "/pedidos?size=2&page=1").body("content.codigo", contains(p1)).body("totalElements", equalTo(3));
        Api.get(cli.token(), "/pedidos?size=500").statusCode(400).contentType("application/problem+json").body("errors.campo", hasItem("size"));
    }

    @Test
    void naoDeveMostrarPedidosDeOutroClienteNaListagemNemNoDetalhe() {
        var loja = Cenarios.loja();
        var a = Cenarios.cliente();
        var b = Cenarios.cliente();
        String pedidoDeA = Cenarios.criar(a, loja);

        Api.get(b.token(), "/pedidos").body("totalElements", equalTo(0));
        Api.get(b.token(), "/pedidos/" + pedidoDeA).statusCode(404);
        Api.get(b.token(), "/pedidos/" + pedidoDeA + "/status").statusCode(404);
        Api.get(b.token(), "/pedidos/" + Api.uuid()).statusCode(404);
        Api.get(b.token(), "/pedidos/nao-e-uuid").statusCode(404);
    }

    @Test
    void deveListarOsPedidosDoRestauranteComFiltroDeStatus() {
        var loja = Cenarios.loja();
        var outra = Cenarios.loja();
        var cli = Cenarios.cliente();
        String p1 = Cenarios.criar(cli, loja);
        String p2 = Cenarios.criar(cli, loja);
        Cenarios.criar(cli, outra);
        Cenarios.aceitar(loja, p1);

        Api.get(loja.dono().token(), "/restaurantes/me/pedidos").statusCode(200)
                .body("content.codigo", contains(p2, p1)).body("totalElements", equalTo(2))
                .body("content[0].clienteNome", equalTo("Ana Cliente"));
        Api.get(loja.dono().token(), "/restaurantes/me/pedidos?status=EM_PREPARO").body("content.codigo", contains(p1));
        Api.get(loja.dono().token(), "/restaurantes/me/pedidos?status=CANCELADO").body("content", hasSize(0));
        Api.get(loja.dono().token(), "/restaurantes/me/pedidos?size=0").statusCode(400);
    }

    @Test
    void deveListarTodosOsPedidosParaOAdminComFiltroELimite() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, loja);
        Api.enviar("POST", cli.token(), "/pedidos/" + pedido + "/cancelar", Cenarios.motivo("x")).statusCode(200);

        Api.get(Api.tokenAdmin(), "/admin/pedidos?status=CANCELADO&size=100").statusCode(200)
                .body("content.status", everyItem(equalTo("CANCELADO"))).body("content.codigo", hasItem(pedido));
        Api.get(Api.tokenAdmin(), "/admin/pedidos?size=500").statusCode(400);
        Api.get(Api.tokenAdmin(), "/admin/pedidos").body("content.size()", lessThanOrEqualTo(20));
    }

    @Test
    void deveExigirAutenticacaoEPerfilNasConsultas() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        Api.get(null, "/pedidos").statusCode(401);
        Api.get(null, "/restaurantes/me/pedidos").statusCode(401);
        Api.get(null, "/admin/pedidos").statusCode(401);
        Api.get(cli.token(), "/admin/pedidos").statusCode(403);
        Api.get(cli.token(), "/restaurantes/me/pedidos").statusCode(403);
        Api.get(loja.dono().token(), "/pedidos").statusCode(403);
        Api.get(loja.dono().token(), "/admin/pedidos").statusCode(403);
    }

    @Test
    void deveManterOClienteInvisivelNaVisaoDoCliente() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, loja);
        Api.get(cli.token(), "/pedidos/" + pedido).body("$", not(hasKey("cliente"))).body("restaurante.codigo", equalTo(loja.dono().codigo()));
        Api.get(cli.token(), "/pedidos/" + pedido).body(not(containsString(cli.cpf())));
    }
}
