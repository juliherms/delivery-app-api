package br.com.juliherms;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import br.com.juliherms.pagamento.application.PagamentoService;
import br.com.juliherms.pedido.application.PedidoService;
import br.com.juliherms.pedido.domain.Pedido;
import br.com.juliherms.shared.NegocioException;
import br.com.juliherms.support.Api;
import br.com.juliherms.support.Cenarios;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.narayana.jta.QuarkusTransactionException;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

@QuarkusTest
class PagamentoPixApiTest {

    @Inject
    PagamentoService pagamentos;
    @Inject
    PedidoService pedidos;
    @Inject
    EntityManager em;

    private static String pagamentoDe(Cenarios.Cli cli, String pedido) {
        return Api.get(cli.token(), "/pedidos/" + pedido).extract().path("pagamento.codigo");
    }

    private static String simular(String pagamento) {
        return "/pagamentos/" + pagamento + "/simular-confirmacao";
    }

    private static String sub(String jwt) {
        String payload = new String(Base64.getUrlDecoder().decode(jwt.split("\\.")[1]), StandardCharsets.UTF_8);
        return io.restassured.path.json.JsonPath.from(payload).getString("sub");
    }

    @Test
    void deveCriarPedidoPixAguardandoPagamentoComCodigoEPrazo() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();

        var resposta = Api.enviar("POST", cli.token(), "/pedidos", Cenarios.pedidoPix(loja)).statusCode(201)
                .header("Location", containsString("/pedidos/"))
                .body("status", equalTo("AGUARDANDO_PAGAMENTO")).body("formaPagamento", equalTo("PIX"))
                .body("total", equalTo(116.4f))
                .body("pagamento.forma", equalTo("PIX")).body("pagamento.status", equalTo("PENDENTE"))
                .body("pagamento.codigo", notNullValue()).body("pagamento.codigoPix", notNullValue())
                .body("pagamento.expiraEm", notNullValue()).body("pagamento.valor", equalTo(116.4f))
                .body("pagamento.ultimos4Digitos", nullValue()).body("pagamento.bandeira", nullValue())
                .extract();

        var criado = OffsetDateTime.parse(resposta.path("criadoEm"));
        var expira = OffsetDateTime.parse(resposta.path("pagamento.expiraEm"));
        long minutos = Duration.between(criado, expira).toMinutes();
        assertTrue(minutos >= 14 && minutos <= 15, "prazo de " + minutos + " minutos");

        String pedido = resposta.path("codigo");
        Api.get(cli.token(), "/pedidos/" + pedido + "/status").body("historico", hasSize(1))
                .body("historico[0].statusNovo", equalTo("AGUARDANDO_PAGAMENTO"))
                .body("historico[0].alteradoPor", equalTo("CLIENTE"));
    }

    @Test
    void deveConfirmarOPedidoQuandoOPixEAprovadoPelaSimulacao() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, Cenarios.pedidoPix(loja));
        String pagamento = pagamentoDe(cli, pedido);

        Api.enviar("POST", cli.token(), simular(pagamento), null).statusCode(200)
                .body("status", equalTo("CONFIRMADO")).body("pagamento.status", equalTo("APROVADO"));

        Api.get(cli.token(), "/pedidos/" + pedido + "/status").body("status", equalTo("CONFIRMADO"))
                .body("historico.statusNovo", contains("AGUARDANDO_PAGAMENTO", "CONFIRMADO"))
                .body("historico.alteradoPor", contains("CLIENTE", "SISTEMA"));
        // depois de pago, o restaurante enxerga e aceita normalmente
        Api.get(loja.dono().token(), "/restaurantes/me/pedidos/" + pedido).statusCode(200);
        Cenarios.aceitar(loja, pedido);
        Api.get(cli.token(), "/pedidos/" + pedido).body("status", equalTo("EM_PREPARO"));
    }

    @Test
    void deveAprovarSozinhoDepoisDoAtrasoQuandoOJobRoda() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, Cenarios.pedidoPix(loja));
        UUID pagamento = UUID.fromString(pagamentoDe(cli, pedido));

        pagamentos.processarPix(pagamento, OffsetDateTime.now().plusSeconds(2));
        Api.get(cli.token(), "/pedidos/" + pedido).body("status", equalTo("AGUARDANDO_PAGAMENTO"));

        pagamentos.processarPix(pagamento, OffsetDateTime.now().plusSeconds(11));
        Api.get(cli.token(), "/pedidos/" + pedido).body("status", equalTo("CONFIRMADO"))
                .body("pagamento.status", equalTo("APROVADO"));
    }

    @Test
    void deveCancelarOPedidoQuandoOPixExpira() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, Cenarios.pedidoPix(loja));
        UUID pagamento = UUID.fromString(pagamentoDe(cli, pedido));

        pagamentos.processarPix(pagamento, OffsetDateTime.now().plusMinutes(16));

        Api.get(cli.token(), "/pedidos/" + pedido).body("status", equalTo("CANCELADO"))
                .body("pagamento.status", equalTo("EXPIRADO"));
        Api.get(cli.token(), "/pedidos/" + pedido + "/status")
                .body("historico.statusNovo", contains("AGUARDANDO_PAGAMENTO", "CANCELADO"))
                .body("historico[-1].alteradoPor", equalTo("SISTEMA"))
                .body("historico[-1].motivo", equalTo("pagamento expirado"));
    }

    @Test
    void deveExpirarEmVezDeAprovarQuandoOPrazoJaVenceu() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, Cenarios.pedidoPix(loja));
        pagamentos.processarPix(UUID.fromString(pagamentoDe(cli, pedido)), OffsetDateTime.now().plusHours(1));
        Api.get(cli.token(), "/pedidos/" + pedido).body("status", equalTo("CANCELADO"))
                .body("pagamento.status", equalTo("EXPIRADO"));
    }

    @Test
    void deveProcessarOMesmoPixUmaUnicaVez() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, Cenarios.pedidoPix(loja));
        UUID pagamento = UUID.fromString(pagamentoDe(cli, pedido));
        var depois = OffsetDateTime.now().plusSeconds(11);

        pagamentos.processarPix(pagamento, depois);
        pagamentos.processarPix(pagamento, depois);
        pagamentos.processarPix(pagamento, OffsetDateTime.now().plusHours(1)); // já aprovado: não expira

        Api.get(cli.token(), "/pedidos/" + pedido + "/status").body("status", equalTo("CONFIRMADO"))
                .body("historico", hasSize(2));
        Api.get(cli.token(), "/pedidos/" + pedido).body("pagamento.status", equalTo("APROVADO"));
    }

    @Test
    void deveCancelarPixPendenteComPagamentoCancelado() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, Cenarios.pedidoPix(loja));

        Api.enviar("POST", cli.token(), "/pedidos/" + pedido + "/cancelar", Cenarios.motivo("Desisti")).statusCode(200)
                .body("status", equalTo("CANCELADO")).body("pagamento.status", equalTo("CANCELADO"));
        Api.get(cli.token(), "/pedidos/" + pedido + "/status").body("historico[-1].alteradoPor", equalTo("CLIENTE"))
                .body("historico[-1].motivo", equalTo("Desisti"));
    }

    @Test
    void naoDeveAprovarNemExpirarPixDepoisDeCanceladoOuExpirado() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();

        String cancelado = Cenarios.criar(cli, Cenarios.pedidoPix(loja));
        String pagCancelado = pagamentoDe(cli, cancelado);
        Api.enviar("POST", cli.token(), "/pedidos/" + cancelado + "/cancelar", Cenarios.motivo("x")).statusCode(200);
        Api.enviar("POST", cli.token(), simular(pagCancelado), null).statusCode(409);
        pagamentos.processarPix(UUID.fromString(pagCancelado), OffsetDateTime.now().plusSeconds(11));
        Api.get(cli.token(), "/pedidos/" + cancelado).body("status", equalTo("CANCELADO"))
                .body("pagamento.status", equalTo("CANCELADO"));

        String expirado = Cenarios.criar(cli, Cenarios.pedidoPix(loja));
        String pagExpirado = pagamentoDe(cli, expirado);
        pagamentos.processarPix(UUID.fromString(pagExpirado), OffsetDateTime.now().plusMinutes(16));
        Api.enviar("POST", cli.token(), simular(pagExpirado), null).statusCode(409);
        Api.get(cli.token(), "/pedidos/" + expirado).body("status", equalTo("CANCELADO"))
                .body("pagamento.status", equalTo("EXPIRADO"));
    }

    @Test
    void deveEstornarOPixAprovadoQuandoORestauranteRecusaOuOClienteCancela() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();

        String p1 = Cenarios.criar(cli, Cenarios.pedidoPix(loja));
        Api.enviar("POST", cli.token(), simular(pagamentoDe(cli, p1)), null).statusCode(200);
        Cenarios.aceitar(loja, p1);
        Api.enviar("POST", loja.dono().token(), "/restaurantes/me/pedidos/" + p1 + "/recusar", Cenarios.motivo("Sem massa"))
                .statusCode(200).body("status", equalTo("CANCELADO")).body("pagamento.status", equalTo("ESTORNADO"));

        String p2 = Cenarios.criar(cli, Cenarios.pedidoPix(loja));
        Api.enviar("POST", cli.token(), simular(pagamentoDe(cli, p2)), null).statusCode(200);
        Api.enviar("POST", cli.token(), "/pedidos/" + p2 + "/cancelar", Cenarios.motivo("Mudei de ideia")).statusCode(200)
                .body("pagamento.status", equalTo("ESTORNADO"));
    }

    @Test
    void deveEsconderDoRestaurantePedidoPixAteConfirmar() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, Cenarios.pedidoPix(loja));
        String donoToken = loja.dono().token();

        Api.get(donoToken, "/restaurantes/me/pedidos").body("content.codigo", not(hasItem(pedido)))
                .body("totalElements", equalTo(0));
        Api.get(donoToken, "/restaurantes/me/pedidos?status=AGUARDANDO_PAGAMENTO").body("content", hasSize(0));
        Api.get(donoToken, "/restaurantes/me/pedidos/" + pedido).statusCode(404);
        Api.enviar("POST", donoToken, "/restaurantes/me/pedidos/" + pedido + "/aceitar", null).statusCode(404);
        Api.enviar("POST", donoToken, "/restaurantes/me/pedidos/" + pedido + "/recusar", Cenarios.motivo("x")).statusCode(404);

        // o Admin e o cliente enxergam
        Api.get(Api.tokenAdmin(), "/admin/pedidos?status=AGUARDANDO_PAGAMENTO&size=100").body("content.codigo", hasItem(pedido));
        Api.get(cli.token(), "/pedidos/" + pedido).statusCode(200);

        Api.enviar("POST", cli.token(), simular(pagamentoDe(cli, pedido)), null).statusCode(200);
        Api.get(donoToken, "/restaurantes/me/pedidos").body("content.codigo", contains(pedido));
        Api.get(donoToken, "/restaurantes/me/pedidos/" + pedido).statusCode(200).body("cliente.nome", equalTo("Ana Cliente"));
    }

    @Test
    void deveRecusarTrocoComPixECartao() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var pix = Cenarios.pedidoPix(loja);
        pix.put("trocoPara", 200);
        Api.enviar("POST", cli.token(), "/pedidos", pix).statusCode(422).body("detail", containsString("dinheiro"));
        var cartao = Cenarios.pedidoCartao(loja, Cenarios.CARTAO_APROVADO);
        cartao.put("trocoPara", 200);
        Api.enviar("POST", cli.token(), "/pedidos", cartao).statusCode(422);
        Api.get(cli.token(), "/pedidos").body("totalElements", equalTo(0));
    }

    @Test
    void deveBarrarSimulacaoDePagamentoQueNaoEPixPendente() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String dinheiro = Cenarios.criar(cli, loja);
        String cartao = Cenarios.criar(cli, Cenarios.pedidoCartao(loja, Cenarios.CARTAO_APROVADO));
        Api.enviar("POST", cli.token(), simular(pagamentoDe(cli, dinheiro)), null).statusCode(409);
        Api.enviar("POST", cli.token(), simular(pagamentoDe(cli, cartao)), null).statusCode(409);
        Api.get(cli.token(), "/pedidos/" + dinheiro).body("pagamento.status", equalTo("PENDENTE"));
        Api.get(cli.token(), "/pedidos/" + cartao).body("pagamento.status", equalTo("APROVADO"));
    }

    @Test
    void deveProtegerOEndpointDeSimulacao() {
        var loja = Cenarios.loja();
        var dono = Cenarios.cliente();
        var outro = Cenarios.cliente();
        String pedido = Cenarios.criar(dono, Cenarios.pedidoPix(loja));
        String pagamento = pagamentoDe(dono, pedido);

        Api.post(simular(pagamento), Map.of()).statusCode(401);
        Api.enviar("POST", outro.token(), simular(pagamento), null).statusCode(404);
        Api.enviar("POST", loja.dono().token(), simular(pagamento), null).statusCode(403);
        Api.enviar("POST", dono.token(), simular(UUID.randomUUID().toString()), null).statusCode(404);
        Api.get(dono.token(), "/pedidos/" + pedido).body("status", equalTo("AGUARDANDO_PAGAMENTO"));

        // o Admin pode
        Api.enviar("POST", Api.tokenAdmin(), simular(pagamento), null).statusCode(200).body("status", equalTo("CONFIRMADO"));
    }

    /** Aprovação já confirmada por outra operação: quem ainda segura a versão antiga do pedido recebe 409. */
    @Test
    void deveTraduzirConflitoDeVersaoPara409QuandoOClienteCancelaComEstadoDesatualizado() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String codigo = Cenarios.criar(cli, Cenarios.pedidoPix(loja));
        String pagamento = pagamentoDe(cli, codigo);
        UUID usuario = UUID.fromString(sub(cli.token()));
        var conflito = new AtomicReference<NegocioException>();

        // o Hibernate marca a transação como rollback-only ao falhar; o commit final lança QuarkusTransactionException
        assertThrows(QuarkusTransactionException.class, () -> QuarkusTransaction.requiringNew().run(() -> {
            var carregado = em.createQuery("select p from Pedido p where p.codigo = :c", Pedido.class)
                    .setParameter("c", UUID.fromString(codigo)).getSingleResult();
            assertEquals("AGUARDANDO_PAGAMENTO", carregado.getStatus().name());

            Api.enviar("POST", cli.token(), simular(pagamento), null).statusCode(200);

            try {
                pedidos.cancelarComoCliente(usuario, UUID.fromString(codigo), "estado antigo");
            } catch (NegocioException e) {
                conflito.set(e);
            }
        }));

        assertNotNull(conflito.get(), "esperava conflito (409)");
        assertEquals(409, conflito.get().getStatus());
        Api.get(cli.token(), "/pedidos/" + codigo).body("status", equalTo("CONFIRMADO"))
                .body("pagamento.status", equalTo("APROVADO"));
        Api.get(cli.token(), "/pedidos/" + codigo + "/status").body("historico", hasSize(2));
    }

    /**
     * Determinístico: a aprovação carrega pedido e pagamento, o cliente cancela e confirma em outra transação, e só então
     * a aprovação tenta gravar com a versão antiga. O service precisa traduzir o conflito do pagamento para 409.
     */
    @Test
    void deveTraduzirConflitoDeVersaoDoPagamentoPara409AoAprovarComEstadoDesatualizado() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String codigo = Cenarios.criar(cli, Cenarios.pedidoPix(loja));
        UUID pagamento = UUID.fromString(pagamentoDe(cli, codigo));
        var conflito = new AtomicReference<NegocioException>();

        assertThrows(QuarkusTransactionException.class, () -> QuarkusTransaction.requiringNew().run(() -> {
            em.createQuery("select p from Pedido p where p.codigo = :c", Pedido.class)
                    .setParameter("c", UUID.fromString(codigo)).getSingleResult();
            var carregado = em.createQuery("select g from Pagamento g where g.codigo = :c", br.com.juliherms.pagamento.domain.Pagamento.class)
                    .setParameter("c", pagamento).getSingleResult();
            assertEquals("PENDENTE", carregado.getStatus().name());

            Api.enviar("POST", cli.token(), "/pedidos/" + codigo + "/cancelar", Cenarios.motivo("cancelei antes")).statusCode(200);

            try {
                pagamentos.aprovarPix(pagamento);
            } catch (NegocioException e) {
                conflito.set(e);
            }
        }));

        assertNotNull(conflito.get(), "esperava conflito (409)");
        assertEquals(409, conflito.get().getStatus());
        assertTrue(conflito.get().getMessage().contains("alterado por outra operação"), conflito.get().getMessage());
        // o cancelamento venceu e a aprovação não deixou rastro
        Api.get(cli.token(), "/pedidos/" + codigo).body("status", equalTo("CANCELADO")).body("pagamento.status", equalTo("CANCELADO"));
        Api.get(cli.token(), "/pedidos/" + codigo + "/status").body("historico", hasSize(2));
    }

    /** Job e cancelamento do cliente disputam o PIX: em qualquer ordem o pedido e o pagamento ficam coerentes. */
    @Test
    void deveManterPedidoEPagamentoCoerentesQuandoJobECancelamentoCorrem() throws Exception {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        for (int rodada = 0; rodada < 6; rodada++) {
            String pedido = Cenarios.criar(cli, Cenarios.pedidoPix(loja));
            UUID pagamento = UUID.fromString(pagamentoDe(cli, pedido));
            var largada = new CountDownLatch(1);
            var executor = Executors.newFixedThreadPool(2);
            List<Future<Integer>> resultados = new ArrayList<>();
            resultados.add(executor.submit(() -> {
                largada.await();
                try {
                    pagamentos.processarPix(pagamento, OffsetDateTime.now().plusSeconds(11));
                    return 200;
                } catch (NegocioException e) {
                    return e.getStatus();
                }
            }));
            resultados.add(executor.submit(() -> {
                largada.await();
                return Api.enviar("POST", cli.token(), "/pedidos/" + pedido + "/cancelar", Cenarios.motivo("corrida"))
                        .extract().statusCode();
            }));
            largada.countDown();
            for (var f : resultados) {
                f.get();
            }
            executor.shutdown();

            var detalhe = Api.get(cli.token(), "/pedidos/" + pedido).extract();
            String statusPedido = detalhe.path("status");
            String statusPagamento = detalhe.path("pagamento.status");
            switch (statusPedido) {
                case "CANCELADO" -> assertTrue(List.of("CANCELADO", "ESTORNADO").contains(statusPagamento),
                        "pedido CANCELADO com pagamento " + statusPagamento);
                case "CONFIRMADO" -> assertEquals("APROVADO", statusPagamento,
                        "pedido CONFIRMADO com pagamento " + statusPagamento);
                default -> fail("estado inesperado: " + statusPedido + "/" + statusPagamento);
            }
        }
    }
}
