package br.com.juliherms;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.juliherms.support.Api;
import br.com.juliherms.support.Cenarios;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import org.junit.jupiter.api.Test;

@QuarkusTest
class PagamentoCartaoApiTest {

    private static final DateTimeFormatter MM_AAAA = DateTimeFormatter.ofPattern("MM/yyyy");

    @Inject
    EntityManager em;

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cartaoDe(Map<String, Object> corpo) {
        return (Map<String, Object>) corpo.get("cartao");
    }

    private static void corpoInvalidoComCampo(Cenarios.Cli cli, Map<String, Object> corpo, String campo) {
        Api.enviar("POST", cli.token(), "/pedidos", corpo).statusCode(400).contentType("application/problem+json")
                .body("errors.campo", hasItem(campo));
    }

    @Test
    void deveCriarPedidoJaConfirmadoComCartaoAprovado() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();

        var resposta = Api.enviar("POST", cli.token(), "/pedidos", Cenarios.pedidoCartao(loja, Cenarios.CARTAO_APROVADO))
                .statusCode(201).header("Location", containsString("/pedidos/"))
                .body("status", equalTo("CONFIRMADO")).body("formaPagamento", equalTo("CARTAO_CREDITO"))
                .body("pagamento.forma", equalTo("CARTAO_CREDITO")).body("pagamento.status", equalTo("APROVADO"))
                .body("pagamento.ultimos4Digitos", equalTo("1111")).body("pagamento.bandeira", equalTo("VISA"))
                .body("pagamento.codigoPix", nullValue()).body("pagamento.expiraEm", nullValue())
                .extract();

        String corpo = resposta.asString();
        assertFalse(corpo.contains("4111111111111111"), "número do cartão na resposta");
        assertFalse(corpo.contains("cvv"), "cvv na resposta");
        assertFalse(corpo.contains("ANA CLIENTE"), "titular na resposta");

        String pedido = resposta.path("codigo");
        Api.get(cli.token(), "/pedidos/" + pedido + "/status")
                .body("historico.statusNovo", contains("AGUARDANDO_PAGAMENTO", "CONFIRMADO"))
                .body("historico.alteradoPor", contains("CLIENTE", "SISTEMA"));
        // já confirmado: o restaurante enxerga e aceita
        Cenarios.aceitar(loja, pedido);
    }

    @Test
    void deveCriarPedidoCanceladoQuandoOCartaoTerminaEmZeroZeroZeroZero() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();

        String pedido = Api.enviar("POST", cli.token(), "/pedidos", Cenarios.pedidoCartao(loja, Cenarios.CARTAO_RECUSADO))
                .statusCode(201)
                .body("status", equalTo("CANCELADO")).body("pagamento.status", equalTo("RECUSADO"))
                .body("pagamento.ultimos4Digitos", equalTo("0000")).body("pagamento.bandeira", equalTo("MASTERCARD"))
                .extract().path("codigo");

        Api.get(cli.token(), "/pedidos/" + pedido + "/status")
                .body("historico.statusAnterior", contains(nullValue(), equalTo("AGUARDANDO_PAGAMENTO")))
                .body("historico.statusNovo", contains("AGUARDANDO_PAGAMENTO", "CANCELADO"))
                .body("historico[1].alteradoPor", equalTo("SISTEMA"))
                .body("historico[1].motivo", equalTo("pagamento recusado"));
        // o pedido recusado existe para o cliente, e o restaurante não consegue agir sobre ele
        Api.get(cli.token(), "/pedidos").body("totalElements", equalTo(1));
        Api.enviar("POST", loja.dono().token(), "/restaurantes/me/pedidos/" + pedido + "/aceitar", null).statusCode(409);
    }

    @Test
    void deveEstornarCartaoAprovadoQuandoClienteOuAdminCancelam() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();

        String p1 = Cenarios.criar(cli, Cenarios.pedidoCartao(loja, Cenarios.CARTAO_APROVADO));
        Api.enviar("POST", cli.token(), "/pedidos/" + p1 + "/cancelar", Cenarios.motivo("Mudei de ideia")).statusCode(200)
                .body("status", equalTo("CANCELADO")).body("pagamento.status", equalTo("ESTORNADO"));

        String p2 = Cenarios.criar(cli, Cenarios.pedidoCartao(loja, Cenarios.CARTAO_APROVADO));
        Cenarios.aceitar(loja, p2);
        Cenarios.pronto(loja, p2);
        Api.enviar("POST", Api.tokenAdmin(), "/admin/pedidos/" + p2 + "/cancelar", Cenarios.motivo("Restaurante bloqueado"))
                .statusCode(200).body("status", equalTo("CANCELADO")).body("pagamento.status", equalTo("ESTORNADO"));
    }

    @Test
    void naoDeveEstornarNemCancelarDeNovoUmPedidoJaRecusado() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, Cenarios.pedidoCartao(loja, Cenarios.CARTAO_RECUSADO));
        Api.enviar("POST", Api.tokenAdmin(), "/admin/pedidos/" + pedido + "/cancelar", Cenarios.motivo("x")).statusCode(409);
        Api.enviar("POST", cli.token(), "/pedidos/" + pedido + "/cancelar", Cenarios.motivo("x")).statusCode(409);
        Api.get(cli.token(), "/pedidos/" + pedido).body("pagamento.status", equalTo("RECUSADO"));
    }

    @Test
    void deveExigirDadosDoCartaoSoParaCartaoDeCredito() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();

        var semCartao = Cenarios.pedido(loja.dono().codigo(), "CARTAO_CREDITO",
                List.of(Cenarios.item(loja.margherita(), 1, null)));
        corpoInvalidoComCampo(cli, semCartao, "cartao");

        var dinheiroComCartao = Cenarios.pedido(loja);
        dinheiroComCartao.put("cartao", Cenarios.cartao(Cenarios.CARTAO_APROVADO));
        corpoInvalidoComCampo(cli, dinheiroComCartao, "cartao");

        var pixComCartao = Cenarios.pedidoPix(loja);
        pixComCartao.put("cartao", Cenarios.cartao(Cenarios.CARTAO_APROVADO));
        corpoInvalidoComCampo(cli, pixComCartao, "cartao");

        Api.get(cli.token(), "/pedidos").body("totalElements", equalTo(0));
    }

    private record Caso(String campo, String valor, String esperado) {
    }

    @Test
    void deveValidarOsCamposDoCartao() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String ano = String.valueOf(YearMonth.now().getYear() + 2);

        var casos = List.of(
                new Caso("numero", "411111111111", "cartao.numero"),
                new Caso("numero", "41111111111111111111", "cartao.numero"),
                new Caso("numero", "4111-1111-1111-1111", "cartao.numero"),
                new Caso("numero", "abcd111111111111", "cartao.numero"),
                new Caso("numero", "", "cartao.numero"),
                new Caso("validade", "13/" + ano, "cartao.validade"),
                new Caso("validade", "00/" + ano, "cartao.validade"),
                new Caso("validade", "1/" + ano, "cartao.validade"),
                new Caso("validade", "12-" + ano, "cartao.validade"),
                new Caso("validade", YearMonth.now().minusMonths(1).format(MM_AAAA), "cartao.validade"),
                new Caso("cvv", "12", "cartao.cvv"),
                new Caso("cvv", "12345", "cartao.cvv"),
                new Caso("cvv", "abc", "cartao.cvv"),
                new Caso("titular", "   ", "cartao.titular"),
                new Caso("titular", "x".repeat(121), "cartao.titular"));
        for (var c : casos) {
            var corpo = Cenarios.pedidoCartao(loja, Cenarios.CARTAO_APROVADO);
            cartaoDe(corpo).put(c.campo(), c.valor());
            Api.enviar("POST", cli.token(), "/pedidos", corpo).statusCode(400)
                    .body("errors.campo", hasItem(c.esperado()));
        }
        Api.get(cli.token(), "/pedidos").body("totalElements", equalTo(0));
    }

    @Test
    void deveAceitarValidadeDoMesCorrenteECvvDeQuatroDigitos() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var corpo = Cenarios.pedidoCartao(loja, Cenarios.CARTAO_APROVADO);
        cartaoDe(corpo).put("validade", YearMonth.now().format(MM_AAAA));
        cartaoDe(corpo).put("cvv", "1234");
        Api.enviar("POST", cli.token(), "/pedidos", corpo).statusCode(201).body("status", equalTo("CONFIRMADO"));
    }

    @Test
    void naoDeveValidarLuhnNemExigirBandeiraConhecida() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        // 1234567890123 falha no Luhn e não tem bandeira conhecida: a simulação aceita
        Api.enviar("POST", cli.token(), "/pedidos", Cenarios.pedidoCartao(loja, "1234567890123")).statusCode(201)
                .body("pagamento.status", equalTo("APROVADO")).body("pagamento.bandeira", equalTo("OUTRA"))
                .body("pagamento.ultimos4Digitos", equalTo("0123"));
    }

    @Test
    void naoDevePersistirNemLogarNumeroCvvNemTitular() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String numero = "4242424242427777";
        var capturado = new ArrayList<String>();
        var handler = new Handler() {
            @Override
            public void publish(LogRecord r) {
                capturado.add(r.getMessage() + " " + Arrays.toString(r.getParameters()));
                if (r.getThrown() != null) {
                    capturado.add(String.valueOf(r.getThrown()));
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        var raiz = java.util.logging.Logger.getLogger("");
        raiz.addHandler(handler);
        String pedido;
        try {
            var corpo = Cenarios.pedidoCartao(loja, numero);
            cartaoDe(corpo).put("cvv", "918");
            cartaoDe(corpo).put("titular", "TITULAR SECRETO");
            pedido = Cenarios.criar(cli, corpo);
            // um corpo inválido também não pode ecoar o cartão
            cartaoDe(corpo).put("validade", "99/9999");
            Api.enviar("POST", cli.token(), "/pedidos", corpo).statusCode(400);
        } finally {
            raiz.removeHandler(handler);
        }

        String logs = String.join("\n", capturado);
        assertFalse(logs.contains(numero), "número do cartão nos logs");
        assertFalse(logs.contains("TITULAR SECRETO"), "titular nos logs");
        assertFalse(logs.contains("cvv=918"), "cvv nos logs");
        assertTrue(logs.contains(pedido), "o log de pedido deve trazer o codigo do pedido");

        // banco: nenhuma coluna da linha do pagamento contém o número, o CVV ou o titular
        @SuppressWarnings("unchecked")
        List<Object> linhas = em.createNativeQuery(
                "select cast(p as text) from pagamento p where p.forma = 'CARTAO_CREDITO' and p.ultimos4_digitos = '7777'")
                .getResultList();
        assertFalse(linhas.isEmpty());
        for (Object linha : linhas) {
            String texto = String.valueOf(linha);
            assertFalse(texto.contains(numero), texto);
            assertFalse(texto.contains("918"), texto);
            assertFalse(texto.contains("TITULAR"), texto);
        }
        // a resposta do detalhe também não traz o cartão
        Api.get(cli.token(), "/pedidos/" + pedido).body("pagamento", not(hasKey("numero")))
                .body("pagamento", not(hasKey("cvv")));
    }

    @Test
    void naoDeveMostrarAoRestauranteNemAoAdminOsDadosDoMeioDePagamento() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String cartao = Cenarios.criar(cli, Cenarios.pedidoCartao(loja, Cenarios.CARTAO_APROVADO));
        String pix = Cenarios.criar(cli, Cenarios.pedidoPix(loja));
        String codigoPix = Api.get(cli.token(), "/pedidos/" + pix).extract().path("pagamento.codigo");
        // a resposta da simulação feita pelo Admin usa a visão do Admin
        Api.enviar("POST", Api.tokenAdmin(), "/pagamentos/" + codigoPix + "/simular-confirmacao", null).statusCode(200)
                .body("pagamento.status", equalTo("APROVADO")).body("pagamento", semDadosDoMeioDePagamento());

        for (String pedido : List.of(cartao, pix)) {
            Api.get(loja.dono().token(), "/restaurantes/me/pedidos/" + pedido).statusCode(200)
                    .body("pagamento.status", equalTo("APROVADO")).body("pagamento.valor", equalTo(116.4f))
                    .body("pagamento", semDadosDoMeioDePagamento());
        }
        // o cliente continua vendo tudo
        Api.get(cli.token(), "/pedidos/" + cartao).body("pagamento.ultimos4Digitos", equalTo("1111"))
                .body("pagamento.bandeira", equalTo("VISA")).body("pagamento.codigo", notNullValue());
        Api.get(cli.token(), "/pedidos/" + pix).body("pagamento.codigoPix", notNullValue());
    }

    private static org.hamcrest.Matcher<Map<String, ?>> semDadosDoMeioDePagamento() {
        return org.hamcrest.Matchers.allOf(not(hasKey("codigo")), not(hasKey("codigoPix")), not(hasKey("ultimos4Digitos")),
                not(hasKey("bandeira")), not(hasKey("expiraEm")));
    }

    @Test
    void deveManterOPedidoDeDinheiroInalterado() {
        // a fatia 4 não pode mudar o dinheiro: nasce CONFIRMADO, sem etapa de pagamento
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, loja);
        Api.get(cli.token(), "/pedidos/" + pedido + "/status").body("historico", hasSize(1))
                .body("historico[0].statusNovo", equalTo("CONFIRMADO"));
    }
}
