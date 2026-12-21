package br.com.juliherms;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.juliherms.entrega.domain.Entregador;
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
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** Reserva da entrega: expiração (job chamado com o instante desejado) e concorrência do aceite. */
@QuarkusTest
class ReservaApiTest {

    private static final Duration VALIDADE = Duration.ofMinutes(15);

    @Inject
    EntityManager em;
    @Inject
    PedidoService pedidos;

    private static String entrega(String pedido, String acao) {
        return "/entregas/" + pedido + "/" + acao;
    }

    private void expirar(String pedido, OffsetDateTime agora) {
        pedidos.liberarReservaExpirada(UUID.fromString(pedido), agora, VALIDADE);
    }

    @Test
    void deveDevolverAListaAReservaNaoRetiradaAposOPrazo() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var entregador = Cenarios.entregador();
        var outro = Cenarios.entregador();
        String pedido = Cenarios.pedidoPronto(cli, loja);
        Api.enviar("POST", entregador.token(), entrega(pedido, "aceitar"), null).statusCode(200);

        expirar(pedido, OffsetDateTime.now().plus(VALIDADE).plusSeconds(5));

        Api.get(cli.token(), "/pedidos/" + pedido).body("status", equalTo("PRONTO_PARA_RETIRADA")).body("$", not(hasKey("entregador")));
        Api.get(cli.token(), "/pedidos/" + pedido + "/status")
                .body("historico.statusNovo", contains("CONFIRMADO", "EM_PREPARO", "PRONTO_PARA_RETIRADA",
                        "ENTREGADOR_ATRIBUIDO", "PRONTO_PARA_RETIRADA"))
                .body("historico[-1].alteradoPor", equalTo("SISTEMA")).body("historico[-1].motivo", equalTo("reserva expirada"));
        Api.get(outro.token(), "/entregas/disponiveis?size=100").body("content.codigo", hasItem(pedido));
        Api.get(entregador.token(), "/entregas/minhas").body("content.codigo", not(hasItem(pedido)));
        // quem perdeu a reserva não age mais sobre o pedido
        Api.enviar("POST", entregador.token(), entrega(pedido, "retirar"), null).statusCode(404);
        Api.enviar("POST", outro.token(), entrega(pedido, "aceitar"), null).statusCode(200);
    }

    @Test
    void naoDeveExpirarAntesDoPrazoNemDuasVezes() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var entregador = Cenarios.entregador();
        String pedido = Cenarios.pedidoPronto(cli, loja);
        Api.enviar("POST", entregador.token(), entrega(pedido, "aceitar"), null).statusCode(200);

        expirar(pedido, OffsetDateTime.now().plus(VALIDADE).minusMinutes(2));
        Api.get(cli.token(), "/pedidos/" + pedido).body("status", equalTo("ENTREGADOR_ATRIBUIDO"));

        var depois = OffsetDateTime.now().plus(VALIDADE).plusMinutes(1);
        expirar(pedido, depois);
        expirar(pedido, depois);
        Api.get(cli.token(), "/pedidos/" + pedido + "/status")
                .body("historico.statusNovo", contains("CONFIRMADO", "EM_PREPARO", "PRONTO_PARA_RETIRADA",
                        "ENTREGADOR_ATRIBUIDO", "PRONTO_PARA_RETIRADA"));
    }

    @Test
    void naoDeveExpirarPedidoJaRetiradoNemCancelado() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var entregador = Cenarios.entregador();
        String retirado = Cenarios.pedidoPronto(cli, loja);
        String cancelado = Cenarios.pedidoPronto(cli, loja);
        Api.enviar("POST", entregador.token(), entrega(retirado, "aceitar"), null).statusCode(200);
        Api.enviar("POST", entregador.token(), entrega(retirado, "retirar"), null).statusCode(200);
        Api.enviar("POST", entregador.token(), entrega(cancelado, "aceitar"), null).statusCode(200);
        Api.enviar("POST", Api.tokenAdmin(), "/admin/pedidos/" + cancelado + "/cancelar", Cenarios.motivo("teste")).statusCode(200);

        var muitoDepois = OffsetDateTime.now().plusDays(1);
        expirar(retirado, muitoDepois);
        expirar(cancelado, muitoDepois);

        Api.get(cli.token(), "/pedidos/" + retirado).body("status", equalTo("SAIU_PARA_ENTREGA"));
        Api.get(cli.token(), "/pedidos/" + cancelado).body("status", equalTo("CANCELADO"));
        Api.enviar("POST", entregador.token(), entrega(retirado, "entregue"), null).statusCode(200);
    }

    @Test
    void deveListarParaOJobSoAsReservasVencidasEDoTipoCerto() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var entregador = Cenarios.entregador();
        String reservado = Cenarios.pedidoPronto(cli, loja);
        String retirado = Cenarios.pedidoPronto(cli, loja);
        String livre = Cenarios.pedidoPronto(cli, loja);
        Api.enviar("POST", entregador.token(), entrega(reservado, "aceitar"), null).statusCode(200);
        Api.enviar("POST", entregador.token(), entrega(retirado, "aceitar"), null).statusCode(200);
        Api.enviar("POST", entregador.token(), entrega(retirado, "retirar"), null).statusCode(200);

        var vencidos = pedidos.codigosComReservaVencida(OffsetDateTime.now().plus(VALIDADE).plusMinutes(1), VALIDADE);
        var naoVencidos = pedidos.codigosComReservaVencida(OffsetDateTime.now(), VALIDADE);

        assertTrue(vencidos.contains(UUID.fromString(reservado)), "reserva vencida deve ser listada");
        assertTrue(!vencidos.contains(UUID.fromString(retirado)), "pedido já retirado não é reserva");
        assertTrue(!vencidos.contains(UUID.fromString(livre)), "pedido sem reserva não é listado");
        assertTrue(!naoVencidos.contains(UUID.fromString(reservado)), "reserva dentro do prazo não é listada");
    }

    @Test
    void deveAceitarExatamenteUmaVezQuandoDoisEntregadoresAceitamJuntos() throws Exception {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var a = Cenarios.entregador();
        var b = Cenarios.entregador();
        String pedido = Cenarios.pedidoPronto(cli, loja);
        var largada = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        List<Future<Integer>> resultados = new ArrayList<>();
        for (var e : List.of(a, b)) {
            resultados.add(executor.submit(() -> {
                largada.await();
                return Api.enviar("POST", e.token(), entrega(pedido, "aceitar"), null).extract().statusCode();
            }));
        }
        largada.countDown();
        List<Integer> status = new ArrayList<>();
        for (var f : resultados) {
            status.add(f.get());
        }
        executor.shutdown();

        assertEquals(1, status.stream().filter(s -> s == 200).count(), "status: " + status);
        assertEquals(1, status.stream().filter(s -> s == 409).count(), "status: " + status);
        Api.get(cli.token(), "/pedidos/" + pedido + "/status")
                .body("historico.statusNovo", contains("CONFIRMADO", "EM_PREPARO", "PRONTO_PARA_RETIRADA", "ENTREGADOR_ATRIBUIDO"));
        // exatamente um dos dois ficou com a entrega
        int comEntrega = 0;
        for (var e : List.of(a, b)) {
            var codigos = Api.get(e.token(), "/entregas/minhas").extract().<List<String>>path("content.codigo");
            if (codigos.contains(pedido)) {
                comEntrega++;
            }
        }
        assertEquals(1, comEntrega);
    }

    /**
     * Determinístico: o segundo entregador carrega o pedido ainda PRONTO, o primeiro aceita (via HTTP) e confirma; só então o
     * segundo tenta reservar com o estado antigo. O {@code @Version} precisa barrar e o service traduzir para 409.
     */
    @Test
    void deveTraduzirConflitoDeVersaoPara409QuandoOAceiteChegaComEstadoDesatualizado() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var primeiro = Cenarios.entregador();
        var segundo = Cenarios.entregador();
        String pedido = Cenarios.pedidoPronto(cli, loja);
        var conflito = new AtomicReference<NegocioException>();

        assertThrows(QuarkusTransactionException.class, () -> QuarkusTransaction.requiringNew().run(() -> {
            em.createQuery("select p from Pedido p where p.codigo = :c", Pedido.class)
                    .setParameter("c", UUID.fromString(pedido)).getSingleResult();
            var entregadorB = em.createQuery("select e from Entregador e where e.codigo = :c", Entregador.class)
                    .setParameter("c", UUID.fromString(segundo.codigo())).getSingleResult();

            Api.enviar("POST", primeiro.token(), entrega(pedido, "aceitar"), null).statusCode(200);

            try {
                pedidos.reservar(entregadorB, UUID.fromString(pedido));
            } catch (NegocioException e) {
                conflito.set(e);
            }
        }));
        assertNotNull(conflito.get(), "esperava NegocioException (409) pelo conflito de versão");
        assertEquals(409, conflito.get().getStatus());

        // o primeiro continua com a entrega; o segundo não deixou rastro
        Api.get(primeiro.token(), "/entregas/" + pedido).statusCode(200).body("status", equalTo("ENTREGADOR_ATRIBUIDO"));
        Api.get(segundo.token(), "/entregas/" + pedido).statusCode(404);
        Api.get(cli.token(), "/pedidos/" + pedido + "/status")
                .body("historico.statusNovo", contains("CONFIRMADO", "EM_PREPARO", "PRONTO_PARA_RETIRADA", "ENTREGADOR_ATRIBUIDO"));
    }

    /** A retirada confirma enquanto o job já tinha lido a reserva como vencida: o pedido segue em SAIU_PARA_ENTREGA. */
    @Test
    void deveManterARetiradaQuandoOJobAcordaDepoisDelaConfirmar() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var entregador = Cenarios.entregador();
        String pedido = Cenarios.pedidoPronto(cli, loja);
        Api.enviar("POST", entregador.token(), entrega(pedido, "aceitar"), null).statusCode(200);
        var agora = OffsetDateTime.now().plus(VALIDADE).plusMinutes(1);

        var vencidos = pedidos.codigosComReservaVencida(agora, VALIDADE);
        assertTrue(vencidos.contains(UUID.fromString(pedido)));
        Api.enviar("POST", entregador.token(), entrega(pedido, "retirar"), null).statusCode(200);
        expirar(pedido, agora);

        Api.get(cli.token(), "/pedidos/" + pedido).body("status", equalTo("SAIU_PARA_ENTREGA"))
                .body("entregador.nome", equalTo("Bruno Entregador"));
        Api.get(entregador.token(), "/entregas/" + pedido).statusCode(200).body("reservadoEm", not(nullValue()));
    }
}
