package br.com.juliherms;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.juliherms.pedido.application.PedidoService;
import br.com.juliherms.pedido.domain.Pedido;
import br.com.juliherms.shared.NegocioException;
import br.com.juliherms.support.Api;
import br.com.juliherms.support.Cenarios;
import br.com.juliherms.support.SseCliente;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.narayana.jta.QuarkusTransactionException;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.net.URL;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** Acompanhamento SSE pela interface pública: um cliente HTTP de verdade lendo o stream enquanto as ações acontecem. */
@QuarkusTest
class AcompanhamentoApiTest {

    @TestHTTPResource
    URL url;
    @Inject
    EntityManager em;
    @Inject
    PedidoService pedidos;

    private SseCliente abrir(String pedido, String token) {
        return SseCliente.abrir(url.toString().replaceAll("/$", ""), "/pedidos/" + pedido + "/acompanhamento", token);
    }

    private static String rota(String pedido, String acao) {
        return "/restaurantes/me/pedidos/" + pedido + "/" + acao;
    }

    private static String entrega(String pedido, String acao) {
        return "/entregas/" + pedido + "/" + acao;
    }

    @Test
    void deveAcompanharAJornadaCompletaEFecharNoEntregue() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var entregador = Cenarios.entregador();
        String pedido = Cenarios.criar(cli, loja);

        try (var sse = abrir(pedido, cli.token())) {
            assertEquals(200, sse.status());
            assertTrue(sse.contentType().startsWith("text/event-stream"), sse.contentType());
            var atual = sse.proximo();
            assertEquals("status", atual.nome());
            assertEquals("CONFIRMADO", atual.json().getString("status"));
            assertEquals(pedido, atual.json().getString("codigo"));
            assertNotNull(atual.json().getString("atualizadoEm"));
            assertNull(atual.json().get("entregador"));

            Api.enviar("POST", loja.dono().token(), rota(pedido, "aceitar"), null).statusCode(200);
            var aceito = sse.proximo();
            assertEquals("CONFIRMADO", aceito.json().getString("statusAnterior"));
            assertEquals("EM_PREPARO", aceito.json().getString("statusNovo"));
            assertEquals("RESTAURANTE", aceito.json().getString("alteradoPor"));

            Api.enviar("POST", loja.dono().token(), rota(pedido, "pronto"), null).statusCode(200);
            assertEquals("PRONTO_PARA_RETIRADA", sse.proximo().status());

            Api.enviar("POST", entregador.token(), entrega(pedido, "aceitar"), null).statusCode(200);
            var atribuido = sse.proximo();
            assertEquals("ENTREGADOR_ATRIBUIDO", atribuido.status());
            assertEquals("Bruno Entregador", atribuido.json().getString("entregador.nome"));
            assertEquals("Moto", atribuido.json().getString("entregador.veiculo"));

            Api.enviar("POST", entregador.token(), entrega(pedido, "retirar"), null).statusCode(200);
            assertEquals("SAIU_PARA_ENTREGA", sse.proximo().status());
            Api.enviar("POST", entregador.token(), entrega(pedido, "entregue"), null).statusCode(200);
            var entregue = sse.proximo();
            assertEquals("ENTREGUE", entregue.status());
            assertEquals("ENTREGADOR", entregue.json().getString("alteradoPor"));
            assertTrue(sse.fechouEm(10), "o servidor deve fechar o stream no ENTREGUE");

            // privacidade: nada do entregador além de nome e veículo; nada de pagamento
            String bruto = sse.bruto();
            assertFalse(bruto.contains(entregador.cpf()) || bruto.contains(entregador.email()), bruto);
            assertFalse(bruto.contains("pagamento") || bruto.contains("telefone") || bruto.contains("cpf"), bruto);
        }
    }

    @Test
    void deveEnviarOEstadoEFecharQuandoOPedidoJaEstaFinalizado() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String cancelado = Cenarios.criar(cli, loja);
        Api.enviar("POST", cli.token(), "/pedidos/" + cancelado + "/cancelar", Cenarios.motivo("Desisti")).statusCode(200);

        try (var sse = abrir(cancelado, cli.token())) {
            assertEquals("CANCELADO", sse.proximo().json().getString("status"));
            assertTrue(sse.fechouEm(10));
            assertTrue(sse.semEventoPor(300), "só o estado atual deve ser enviado");
        }
    }

    @Test
    void deveEmitirOCancelamentoComMotivoEFechar() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, loja);

        try (var sse = abrir(pedido, cli.token())) {
            sse.proximo();
            Api.enviar("POST", cli.token(), "/pedidos/" + pedido + "/cancelar", Cenarios.motivo("Desisti")).statusCode(200);
            var evento = sse.proximo();
            assertEquals("CANCELADO", evento.json().getString("statusNovo"));
            assertEquals("CLIENTE", evento.json().getString("alteradoPor"));
            assertEquals("Desisti", evento.json().getString("motivo"));
            assertTrue(sse.fechouEm(10));
        }
    }

    @Test
    void deveRetirarOEntregadorDoEventoQuandoElaDesisteOuAReservaExpira() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var entregador = Cenarios.entregador();
        String pedido = Cenarios.pedidoPronto(cli, loja);
        Api.enviar("POST", entregador.token(), entrega(pedido, "aceitar"), null).statusCode(200);

        try (var sse = abrir(pedido, cli.token())) {
            var atual = sse.proximo();
            assertEquals("ENTREGADOR_ATRIBUIDO", atual.json().getString("status"));
            assertEquals("Bruno Entregador", atual.json().getString("entregador.nome"));

            Api.enviar("POST", entregador.token(), entrega(pedido, "desistir"), Map.of("motivo", "pneu")).statusCode(200);
            var desistencia = sse.proximo();
            assertEquals("PRONTO_PARA_RETIRADA", desistencia.json().getString("statusNovo"));
            assertEquals("ENTREGADOR", desistencia.json().getString("alteradoPor"));
            assertNull(desistencia.json().get("entregador"));

            Api.enviar("POST", entregador.token(), entrega(pedido, "aceitar"), null).statusCode(200);
            assertEquals("ENTREGADOR_ATRIBUIDO", sse.proximo().status());
            pedidos.liberarReservaExpirada(UUID.fromString(pedido), OffsetDateTime.now().plusHours(1), Duration.ofMinutes(15));
            var expirada = sse.proximo();
            assertEquals("PRONTO_PARA_RETIRADA", expirada.json().getString("statusNovo"));
            assertEquals("SISTEMA", expirada.json().getString("alteradoPor"));
            assertEquals("reserva expirada", expirada.json().getString("motivo"));
            assertNull(expirada.json().get("entregador"));
        }
    }

    @Test
    void deveConfirmarOPixAprovadoPeloSistemaNoStream() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, Cenarios.pedidoPix(loja));
        String pagamento = Api.get(cli.token(), "/pedidos/" + pedido).extract().path("pagamento.codigo");

        try (var sse = abrir(pedido, cli.token())) {
            assertEquals("AGUARDANDO_PAGAMENTO", sse.proximo().json().getString("status"));
            Api.enviar("POST", cli.token(), "/pagamentos/" + pagamento + "/simular-confirmacao", null).statusCode(200);
            var evento = sse.proximo();
            assertEquals("CONFIRMADO", evento.json().getString("statusNovo"));
            assertEquals("SISTEMA", evento.json().getString("alteradoPor"));
        }
    }

    @Test
    void deveEntregarOEventoSoAoStreamDoPedidoQueMudou() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var outro = Cenarios.cliente();
        String meu = Cenarios.criar(cli, loja);
        String dele = Cenarios.criar(outro, loja);

        try (var a = abrir(meu, cli.token()); var b = abrir(dele, outro.token())) {
            a.proximo();
            b.proximo();
            Api.enviar("POST", loja.dono().token(), rota(meu, "aceitar"), null).statusCode(200);
            assertEquals("EM_PREPARO", a.proximo().status());
            assertTrue(b.semEventoPor(500), "o outro pedido não mudou");
        }
    }

    @Test
    void deveResponderProblemDetailsAntesDeAbrirOStream() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var outro = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, loja);

        for (String caminho : new String[] {pedido, UUID.randomUUID().toString()}) {
            try (var sse = abrir(caminho, outro.token())) {
                assertEquals(404, sse.status());
                assertTrue(sse.contentType().contains("application/problem+json"), sse.contentType());
            }
        }
        try (var sse = abrir("nao-e-uuid", cli.token())) {
            assertEquals(404, sse.status());
        }
        try (var sse = abrir(pedido, null)) {
            assertEquals(401, sse.status());
        }
        try (var sse = abrir(pedido, loja.dono().token())) {
            assertEquals(403, sse.status());
        }
        try (var sse = abrir(pedido, Api.tokenAdmin())) {
            assertEquals(403, sse.status());
        }
        try (var sse = abrir(pedido, Cenarios.entregador().token())) {
            assertEquals(403, sse.status());
        }
        // token na URL não vale: só o cabeçalho Authorization
        try (var sse = SseCliente.abrir(url.toString().replaceAll("/$", ""),
                "/pedidos/" + pedido + "/acompanhamento?token=" + cli.token(), null)) {
            assertEquals(401, sse.status());
        }
    }

    /**
     * Determinístico: uma transação lê o pedido, outra operação o altera e confirma, e só então a primeira tenta cancelar com o
     * estado antigo. O conflito vira 409 e o stream recebe só a transição vencedora.
     */
    @Test
    void naoDeveEmitirEventoDeTransicaoQueFalhouPorConflito() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, loja);
        UUID usuarioDoCliente = UUID.fromString(Api.subDe(cli.token()));
        var conflito = new AtomicReference<NegocioException>();

        try (var sse = abrir(pedido, cli.token())) {
            sse.proximo();
            assertThrows(QuarkusTransactionException.class, () -> QuarkusTransaction.requiringNew().run(() -> {
                em.createQuery("select p from Pedido p where p.codigo = :c", Pedido.class)
                        .setParameter("c", UUID.fromString(pedido)).getSingleResult();
                Api.enviar("POST", loja.dono().token(), rota(pedido, "aceitar"), null).statusCode(200);
                try {
                    pedidos.cancelarComoCliente(usuarioDoCliente, UUID.fromString(pedido), "estado antigo");
                } catch (NegocioException e) {
                    conflito.set(e);
                }
            }));
            assertNotNull(conflito.get(), "esperava o conflito de versão");
            assertEquals(409, conflito.get().getStatus());

            assertEquals("EM_PREPARO", sse.proximo().status());
            assertTrue(sse.semEventoPor(700), "a transição que perdeu não pode gerar evento");
        }
        Api.get(cli.token(), "/pedidos/" + pedido).body("status", equalTo("EM_PREPARO"));
    }

    /** A transição é gravada e anunciada, mas a transação desfaz depois: o stream não pode mostrar um status que nunca existiu. */
    @Test
    void naoDeveEmitirEventoDeTransicaoDesfeitaPorRollback() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, loja);
        UUID usuarioDoCliente = UUID.fromString(Api.subDe(cli.token()));

        try (var sse = abrir(pedido, cli.token())) {
            sse.proximo();
            assertThrows(IllegalStateException.class, () -> QuarkusTransaction.requiringNew().run(() -> {
                pedidos.cancelarComoCliente(usuarioDoCliente, UUID.fromString(pedido), "vai desfazer");
                throw new IllegalStateException("falha depois da transição");
            }));
            assertTrue(sse.semEventoPor(700), "transição desfeita não pode gerar evento");
        }
        Api.get(cli.token(), "/pedidos/" + pedido).body("status", equalTo("CONFIRMADO"));
    }

    @Test
    void deveContinuarFuncionandoQuandoOClienteDesconectaNoMeio() throws Exception {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, loja);
        var sse = abrir(pedido, cli.token());
        sse.proximo();
        sse.close();
        // a desconexão é detectada na próxima escrita: força uma transição e depois outra
        Api.enviar("POST", loja.dono().token(), rota(pedido, "aceitar"), null).statusCode(200);
        Thread.sleep(300);
        Api.enviar("POST", loja.dono().token(), rota(pedido, "pronto"), null).statusCode(200);
        Api.get(cli.token(), "/pedidos/" + pedido).body("status", equalTo("PRONTO_PARA_RETIRADA"))
                .body("restaurante.nome", containsString("Pizzaria"));
    }
}
