package br.com.juliherms;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

@QuarkusTest
class PedidoTransicoesApiTest {

    @Inject
    EntityManager em;
    @Inject
    PedidoService pedidos;

    private static String rota(String pedido, String acao) {
        return "/restaurantes/me/pedidos/" + pedido + "/" + acao;
    }

    @Test
    void deveAceitarERegistrarNoHistorico() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, loja);

        Api.enviar("POST", loja.dono().token(), rota(pedido, "aceitar"), null).statusCode(200)
                .body("status", equalTo("EM_PREPARO")).body("cliente.nome", equalTo("Ana Cliente"));

        Api.get(cli.token(), "/pedidos/" + pedido + "/status").statusCode(200)
                .body("status", equalTo("EM_PREPARO"))
                .body("historico.statusNovo", contains("CONFIRMADO", "EM_PREPARO"))
                .body("historico.alteradoPor", contains("CLIENTE", "RESTAURANTE"));
    }

    @Test
    void deveMarcarComoProntoParaRetirada() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, loja);
        Cenarios.aceitar(loja, pedido);

        Api.enviar("POST", loja.dono().token(), rota(pedido, "pronto"), null).statusCode(200)
                .body("status", equalTo("PRONTO_PARA_RETIRADA"));
        Api.get(cli.token(), "/pedidos/" + pedido + "/status").body("historico", hasSize(3));
    }

    @Test
    void deveRetornar409EmTransicaoInvalidaSemAlterarOStatus() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, loja);

        Api.enviar("POST", loja.dono().token(), rota(pedido, "pronto"), null).statusCode(409)
                .contentType("application/problem+json");
        Cenarios.aceitar(loja, pedido);
        Api.enviar("POST", loja.dono().token(), rota(pedido, "aceitar"), null).statusCode(409);

        Api.get(cli.token(), "/pedidos/" + pedido + "/status").body("status", equalTo("EM_PREPARO"))
                .body("historico", hasSize(2));
    }

    @Test
    void deveCancelarPeloClienteAntesDoAceiteEMarcarOPagamentoComoCancelado() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, loja);

        Api.enviar("POST", cli.token(), "/pedidos/" + pedido + "/cancelar", Cenarios.motivo("Mudei de ideia")).statusCode(200)
                .body("status", equalTo("CANCELADO")).body("pagamento.status", equalTo("CANCELADO"));

        Api.get(cli.token(), "/pedidos/" + pedido + "/status")
                .body("historico[-1].statusNovo", equalTo("CANCELADO"))
                .body("historico[-1].alteradoPor", equalTo("CLIENTE"))
                .body("historico[-1].motivo", equalTo("Mudei de ideia"));
    }

    @Test
    void deveExigirMotivoNoCancelamentoESemAlterarOStatus() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, loja);
        String url = "/pedidos/" + pedido + "/cancelar";

        Api.enviar("POST", cli.token(), url, Map.of()).statusCode(400).body("errors.campo", hasItem("motivo"));
        Api.enviar("POST", cli.token(), url, Map.of("motivo", "   ")).statusCode(400).body("errors.campo", hasItem("motivo"));
        Api.enviar("POST", cli.token(), url, Map.of("motivo", "x".repeat(301))).statusCode(400);
        Api.enviar("POST", cli.token(), url, null).statusCode(400).body("errors.campo", hasItem("corpo"));
        Api.get(cli.token(), "/pedidos/" + pedido).body("status", equalTo("CONFIRMADO"));
    }

    @Test
    void naoDeveDeixarOClienteCancelarDepoisDoAceite() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, loja);
        Cenarios.aceitar(loja, pedido);

        Api.enviar("POST", cli.token(), "/pedidos/" + pedido + "/cancelar", Cenarios.motivo("tarde demais")).statusCode(409);
        Api.get(cli.token(), "/pedidos/" + pedido).body("status", equalTo("EM_PREPARO")).body("pagamento.status", equalTo("PENDENTE"));
    }

    @Test
    void deveDeixarORestauranteRecusarEmConfirmadoEEmPreparoComMotivo() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();

        String confirmado = Cenarios.criar(cli, loja);
        Api.enviar("POST", loja.dono().token(), rota(confirmado, "recusar"), Cenarios.motivo("Sem entregador")).statusCode(200)
                .body("status", equalTo("CANCELADO")).body("pagamento.status", equalTo("CANCELADO"));

        String emPreparo = Cenarios.criar(cli, loja);
        Cenarios.aceitar(loja, emPreparo);
        Api.enviar("POST", loja.dono().token(), rota(emPreparo, "recusar"), Cenarios.motivo("Acabou o ingrediente")).statusCode(200)
                .body("status", equalTo("CANCELADO"));

        // o cliente enxerga o motivo
        Api.get(cli.token(), "/pedidos/" + emPreparo + "/status")
                .body("historico[-1].motivo", equalTo("Acabou o ingrediente"))
                .body("historico[-1].alteradoPor", equalTo("RESTAURANTE"));
    }

    @Test
    void deveExigirMotivoNaRecusa() {
        var loja = Cenarios.loja();
        String pedido = Cenarios.criar(Cenarios.cliente(), loja);
        Api.enviar("POST", loja.dono().token(), rota(pedido, "recusar"), Map.of()).statusCode(400)
                .body("errors.campo", hasItem("motivo"));
        Api.enviar("POST", loja.dono().token(), rota(pedido, "recusar"), null).statusCode(400)
                .body("errors.campo", hasItem("corpo"));
    }

    @Test
    void naoDeveDeixarORestauranteRecusarDepoisDePronto() {
        var loja = Cenarios.loja();
        String pedido = Cenarios.criar(Cenarios.cliente(), loja);
        Cenarios.aceitar(loja, pedido);
        Cenarios.pronto(loja, pedido);
        Api.enviar("POST", loja.dono().token(), rota(pedido, "recusar"), Cenarios.motivo("tarde")).statusCode(409);
    }

    @Test
    void deveDeixarOAdminCancelarPedidoProntoEBarrarOJaCancelado() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, loja);
        Cenarios.aceitar(loja, pedido);
        Cenarios.pronto(loja, pedido);

        Api.enviar("POST", Api.tokenAdmin(), "/admin/pedidos/" + pedido + "/cancelar", Cenarios.motivo("Restaurante bloqueado")).statusCode(200)
                .body("status", equalTo("CANCELADO")).body("pagamento.status", equalTo("CANCELADO"));
        Api.get(cli.token(), "/pedidos/" + pedido + "/status")
                .body("historico[-1].alteradoPor", equalTo("ADMIN")).body("historico[-1].motivo", equalTo("Restaurante bloqueado"));

        Api.enviar("POST", Api.tokenAdmin(), "/admin/pedidos/" + pedido + "/cancelar", Cenarios.motivo("de novo")).statusCode(409);
        Api.enviar("POST", Api.tokenAdmin(), "/admin/pedidos/" + Api.uuid() + "/cancelar", Cenarios.motivo("x")).statusCode(404);
        Api.enviar("POST", Api.tokenAdmin(), "/admin/pedidos/" + pedido + "/cancelar", Map.of()).statusCode(400);
    }

    @Test
    void naoDevePermitirCancelarPedidoDeOutroOuCancelarSemSerAdmin() {
        var loja = Cenarios.loja();
        var dono = Cenarios.cliente();
        var outro = Cenarios.cliente();
        String pedido = Cenarios.criar(dono, loja);

        Api.enviar("POST", outro.token(), "/pedidos/" + pedido + "/cancelar", Cenarios.motivo("x")).statusCode(404);
        Api.enviar("POST", dono.token(), "/admin/pedidos/" + pedido + "/cancelar", Cenarios.motivo("x")).statusCode(403);
        Api.enviar("POST", loja.dono().token(), "/admin/pedidos/" + pedido + "/cancelar", Cenarios.motivo("x")).statusCode(403);
        Api.get(dono.token(), "/pedidos/" + pedido).body("status", equalTo("CONFIRMADO"));
    }

    @Test
    void deveIsolarOsRestaurantesRetornando404() {
        var a = Cenarios.loja();
        var b = Cenarios.loja();
        String pedidoDeA = Cenarios.criar(Cenarios.cliente(), a);

        for (String acao : List.of("aceitar", "pronto")) {
            Api.enviar("POST", b.dono().token(), rota(pedidoDeA, acao), null).statusCode(404);
        }
        Api.enviar("POST", b.dono().token(), rota(pedidoDeA, "recusar"), Cenarios.motivo("x")).statusCode(404);
        Api.get(b.dono().token(), "/restaurantes/me/pedidos/" + pedidoDeA).statusCode(404);
        Api.get(a.dono().token(), "/restaurantes/me/pedidos/" + pedidoDeA).statusCode(200);
    }

    @Test
    void deveExigirPerfilRestauranteNasAcoesDeRestaurante() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, loja);
        Api.enviar("POST", cli.token(), rota(pedido, "aceitar"), null).statusCode(403);
        Api.enviar("POST", Api.tokenAdmin(), rota(pedido, "aceitar"), null).statusCode(403);
        Api.post(rota(pedido, "aceitar"), Map.of()).statusCode(401);
    }

    @Test
    void deveContinuarAceitandoQuandoORestauranteFoiBloqueadoOuFechadoDepoisDoPedido() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, loja);

        Api.mudarStatus(loja.dono().codigo(), "BLOQUEADO");
        Api.get(loja.dono().token(), "/restaurantes/me").body("aberto", equalTo(false));

        Api.enviar("POST", loja.dono().token(), rota(pedido, "aceitar"), null).statusCode(200).body("status", equalTo("EM_PREPARO"));
        Api.enviar("POST", loja.dono().token(), rota(pedido, "pronto"), null).statusCode(200);
        // mas pedidos novos não entram em restaurante bloqueado
        Api.enviar("POST", Cenarios.cliente().token(), "/pedidos", Cenarios.pedido(loja)).statusCode(404);
    }

    @Test
    void deveAceitarExatamenteUmaOperacaoQuandoAceiteECancelamentoChegamJuntos() throws Exception {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, loja);
        var largada = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        List<Future<Integer>> resultados = new ArrayList<>();
        resultados.add(executor.submit(() -> {
            largada.await();
            return Api.enviar("POST", loja.dono().token(), rota(pedido, "aceitar"), null).extract().statusCode();
        }));
        resultados.add(executor.submit(() -> {
            largada.await();
            return Api.enviar("POST", cli.token(), "/pedidos/" + pedido + "/cancelar", Cenarios.motivo("corrida")).extract().statusCode();
        }));
        largada.countDown();
        List<Integer> status = new ArrayList<>();
        for (var f : resultados) {
            status.add(f.get());
        }
        executor.shutdown();

        assertEquals(1, status.stream().filter(s -> s == 200).count(), "status: " + status);
        assertEquals(1, status.stream().filter(s -> s == 409).count(), "status: " + status);
        // criação + exatamente uma transição a partir de CONFIRMADO
        Api.get(cli.token(), "/pedidos/" + pedido + "/status").body("historico", hasSize(2));
    }

    /**
     * Determinístico: uma transação carrega o pedido, outra operação (via HTTP) o altera e confirma, e só então a primeira
     * tenta cancelar com o estado antigo. O {@code @Version} precisa barrar e o service precisa traduzir para 409.
     */
    @Test
    void deveTraduzirConflitoDeVersaoPara409AoCancelarComEstadoDesatualizado() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String codigo = Cenarios.criar(cli, loja);
        UUID usuarioDoCliente = UUID.fromString(sub(cli.token()));

        // o Hibernate marca a transação como rollback-only ao falhar; o commit final lança RollbackException (esperado)
        // as asserções de dentro ficam num holder: o assertThrows externo engoliria qualquer falha delas
        var conflito = new java.util.concurrent.atomic.AtomicReference<NegocioException>();
        assertThrows(QuarkusTransactionException.class, () -> QuarkusTransaction.requiringNew().run(() -> {
            var carregado = em.createQuery("select p from Pedido p where p.codigo = :c", Pedido.class)
                    .setParameter("c", UUID.fromString(codigo)).getSingleResult();
            assertEquals("CONFIRMADO", carregado.getStatus().name());

            // outra "operação" altera e confirma enquanto esta transação ainda segura a versão antiga
            Api.enviar("POST", loja.dono().token(), rota(codigo, "aceitar"), null).statusCode(200);

            try {
                pedidos.cancelarComoCliente(usuarioDoCliente, UUID.fromString(codigo), "estado antigo");
            } catch (NegocioException e) {
                conflito.set(e);
            }
        }));
        org.junit.jupiter.api.Assertions.assertNotNull(conflito.get(), "esperava NegocioException (409) pelo conflito de versão");
        assertEquals(409, conflito.get().getStatus());
        assertTrue(conflito.get().getMessage().contains("alterado por outra operação"), conflito.get().getMessage());

        // o vencedor (aceite) permanece; o perdedor não deixou rastro
        Api.get(cli.token(), "/pedidos/" + codigo + "/status").body("status", equalTo("EM_PREPARO"))
                .body("historico", hasSize(2)).body("historico.statusNovo", contains("CONFIRMADO", "EM_PREPARO"));
        Api.get(cli.token(), "/pedidos/" + codigo).body("pagamento.status", equalTo("PENDENTE"));
    }

    private static String sub(String jwt) {
        String payload = new String(java.util.Base64.getUrlDecoder().decode(jwt.split("\\.")[1]), java.nio.charset.StandardCharsets.UTF_8);
        return io.restassured.path.json.JsonPath.from(payload).getString("sub");
    }

    @Test
    void deveRetornarProblemDetailsEmTodosOs409DeTransicao() {
        var loja = Cenarios.loja();
        String pedido = Cenarios.criar(Cenarios.cliente(), loja);
        Api.enviar("POST", loja.dono().token(), rota(pedido, "pronto"), null)
                .statusCode(409).contentType("application/problem+json").body("detail", containsString("Transição inválida"));
    }
}
