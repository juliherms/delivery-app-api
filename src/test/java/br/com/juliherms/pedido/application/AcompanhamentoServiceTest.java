package br.com.juliherms.pedido.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.juliherms.pedido.api.TransicaoResponse;
import br.com.juliherms.pedido.domain.Ator;
import br.com.juliherms.pedido.domain.StatusPedido;
import br.com.juliherms.support.Api;
import br.com.juliherms.support.Cenarios;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/** Componente de broadcast: ordenação, deduplicação, vazamento, keep-alive e tempo máximo (sem HTTP). */
@QuarkusTest
class AcompanhamentoServiceTest {

    @Inject
    PedidoService pedidos;

    private AcompanhamentoService servico(Duration keepAlive, Duration tempoMaximo) {
        return new AcompanhamentoService(pedidos, new AcompanhamentoConfig() {
            @Override
            public Duration keepAlive() {
                return keepAlive;
            }

            @Override
            public Duration tempoMaximo() {
                return tempoMaximo;
            }
        });
    }

    private static PedidoStatusAlterado evento(UUID codigo, long versao, StatusPedido novo) {
        return new PedidoStatusAlterado(codigo, versao, novo,
                new TransicaoResponse(codigo, StatusPedido.CONFIRMADO, novo, Ator.RESTAURANTE, null, OffsetDateTime.now(), null));
    }

    private static void esperar(java.util.function.BooleanSupplier condicao, String mensagem) throws Exception {
        long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condicao.getAsBoolean()) {
            if (System.nanoTime() > limite) {
                throw new AssertionError(mensagem);
            }
            Thread.sleep(20);
        }
    }

    @Test
    void deveEntregarEmOrdemEDescartarOQueJaEstavaNoEstadoInicial() throws Exception {
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, Cenarios.loja());
        UUID codigo = UUID.fromString(pedido);
        UUID usuario = UUID.fromString(Api.subDe(cli.token()));
        var servico = servico(Duration.ofMinutes(1), Duration.ofMinutes(30));
        long inicial = pedidos.estadoParaAcompanhamento(usuario, codigo).versao();

        // a assinatura existe antes de a conexão ser lida: eventos chegam "fora de ordem" e um já estava no estado inicial
        var multi = servico.acompanhar(usuario, codigo);
        servico.publicar(evento(codigo, inicial + 2, StatusPedido.PRONTO_PARA_RETIRADA));
        servico.publicar(evento(codigo, inicial, StatusPedido.CONFIRMADO));
        servico.publicar(evento(codigo, inicial + 1, StatusPedido.EM_PREPARO));
        List<Mensagem> recebidas = new CopyOnWriteArrayList<>();
        multi.subscribe().with(recebidas::add);

        esperar(() -> recebidas.size() >= 3, "esperava estado + 2 transições: " + recebidas);
        assertTrue(recebidas.get(0) instanceof Mensagem.Estado);
        assertEquals(StatusPedido.EM_PREPARO, ((Mensagem.Transicao) recebidas.get(1)).dados().statusNovo());
        assertEquals(StatusPedido.PRONTO_PARA_RETIRADA, ((Mensagem.Transicao) recebidas.get(2)).dados().statusNovo());
        // evento repetido (mesma versão) depois de aberto também é descartado
        servico.publicar(evento(codigo, inicial + 2, StatusPedido.PRONTO_PARA_RETIRADA));
        Thread.sleep(200);
        assertEquals(3, recebidas.size(), recebidas.toString());
    }

    @Test
    void deveRemoverAAssinaturaQuandoOClienteCancelaOuONegocioEncerra() throws Exception {
        var cli = Cenarios.cliente();
        String pedido = Cenarios.criar(cli, Cenarios.loja());
        UUID codigo = UUID.fromString(pedido);
        UUID usuario = UUID.fromString(Api.subDe(cli.token()));
        var servico = servico(Duration.ofMinutes(1), Duration.ofMinutes(30));

        var multi = servico.acompanhar(usuario, codigo);
        assertEquals(1, servico.assinaturas(), "registrada antes de a conexão ser lida");
        var a = multi.subscribe().with(m -> { });
        esperar(() -> servico.assinaturas() == 1, "assinatura ativa");
        a.cancel();
        esperar(() -> servico.assinaturas() == 0, "assinatura deve sair do mapa ao cancelar");

        var b = servico.acompanhar(usuario, codigo);
        b.subscribe().with(m -> { });
        servico.publicar(evento(codigo, Long.MAX_VALUE, StatusPedido.CANCELADO));
        esperar(() -> servico.assinaturas() == 0, "assinatura deve sair do mapa ao fechar no estado final");
    }

    @Test
    void deveLimparAAssinaturaQuandoOPedidoNaoEDoCliente() {
        var dono = Cenarios.cliente();
        var outro = Cenarios.cliente();
        UUID codigo = UUID.fromString(Cenarios.criar(dono, Cenarios.loja()));
        var servico = servico(Duration.ofMinutes(1), Duration.ofMinutes(30));

        org.junit.jupiter.api.Assertions.assertThrows(br.com.juliherms.shared.NegocioException.class,
                () -> servico.acompanhar(UUID.fromString(Api.subDe(outro.token())), codigo));
        assertEquals(0, servico.assinaturas(), "404 não pode deixar assinatura pendurada");
    }

    @Test
    void deveEnviarKeepAliveEEncerrarPeloTempoMaximo() throws Exception {
        var cli = Cenarios.cliente();
        UUID codigo = UUID.fromString(Cenarios.criar(cli, Cenarios.loja()));
        UUID usuario = UUID.fromString(Api.subDe(cli.token()));
        var servico = servico(Duration.ofMillis(100), Duration.ofMillis(700));

        List<Mensagem> recebidas = new CopyOnWriteArrayList<>();
        var concluido = new java.util.concurrent.atomic.AtomicBoolean();
        servico.acompanhar(usuario, codigo).subscribe().with(recebidas::add, e -> { }, () -> concluido.set(true));

        esperar(concluido::get, "o servidor deve encerrar o stream sem evento real pelo tempo máximo");
        assertTrue(recebidas.stream().anyMatch(m -> m == Mensagem.KeepAlive.INSTANCIA), recebidas.toString());
        assertEquals(0, servico.assinaturas());
    }
}
