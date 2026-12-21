package br.com.juliherms.pedido.application;

import br.com.juliherms.pedido.domain.StatusPedido;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.subscription.Cancellable;
import io.smallrye.mutiny.subscription.MultiEmitter;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.jboss.logging.Logger;

/**
 * Acompanhamento do pedido em tempo real. As assinaturas vivem na memória desta instância (limitação conhecida): o cliente
 * só recebe as transições feitas aqui. A assinatura é registrada ANTES de ler o estado atual, e os eventos são ordenados
 * pela versão do pedido, então nenhuma transição se perde nem chega fora de ordem.
 */
@ApplicationScoped
public class AcompanhamentoService {

    private static final Logger LOG = Logger.getLogger(AcompanhamentoService.class);

    private final PedidoService pedidos;
    private final AcompanhamentoConfig config;
    private final ConcurrentHashMap<UUID, Set<Assinante>> assinantes = new ConcurrentHashMap<>();

    public AcompanhamentoService(PedidoService pedidos, AcompanhamentoConfig config) {
        this.pedidos = pedidos;
        this.config = config;
    }

    /** Lança 404 (antes de qualquer stream) se o pedido não for do cliente. */
    public Multi<Mensagem> acompanhar(UUID usuario, UUID codigo) {
        var assinante = new Assinante(codigo);
        registrar(assinante);
        PedidoService.EstadoInicial inicial;
        try {
            inicial = pedidos.estadoParaAcompanhamento(usuario, codigo);
        } catch (RuntimeException e) {
            remover(assinante);
            throw e;
        }
        LOG.infof("Acompanhamento aberto: pedido %s", codigo);
        return Multi.createFrom().<Mensagem>emitter(emissor -> assinante.iniciar(emissor, inicial, config, () -> {
            remover(assinante);
            LOG.infof("Acompanhamento encerrado: pedido %s", codigo);
        }));
    }

    /** Só depois do commit: transição com rollback ou conflito de versão não chega ao stream. */
    void aoAlterar(@Observes(during = TransactionPhase.AFTER_SUCCESS) PedidoStatusAlterado evento) {
        publicar(evento);
    }

    void publicar(PedidoStatusAlterado evento) {
        var conjunto = assinantes.get(evento.codigo());
        if (conjunto != null) {
            conjunto.forEach(a -> a.receber(evento));
        }
    }

    int assinaturas() {
        return assinantes.values().stream().mapToInt(Set::size).sum();
    }

    private void registrar(Assinante a) {
        assinantes.computeIfAbsent(a.codigo, k -> ConcurrentHashMap.newKeySet()).add(a);
    }

    private void remover(Assinante a) {
        assinantes.computeIfPresent(a.codigo, (k, conjunto) -> {
            conjunto.remove(a);
            return conjunto.isEmpty() ? null : conjunto;
        });
    }

    private static boolean final_(StatusPedido s) {
        return s == StatusPedido.ENTREGUE || s == StatusPedido.CANCELADO;
    }

    /** Uma conexão. Todo acesso ao emissor é serializado pelo monitor. */
    private static final class Assinante {

        private final UUID codigo;
        private final List<PedidoStatusAlterado> pendentes = new ArrayList<>();
        private MultiEmitter<? super Mensagem> emissor;
        private long versaoVista;
        private boolean encerrado;
        private Instant ultimoEvento = Instant.now();
        private Cancellable relogio;

        Assinante(UUID codigo) {
            this.codigo = codigo;
        }

        synchronized void receber(PedidoStatusAlterado evento) {
            if (encerrado) {
                return;
            }
            if (emissor == null) {
                pendentes.add(evento);
                return;
            }
            entregar(evento);
        }

        synchronized void iniciar(MultiEmitter<? super Mensagem> novo, PedidoService.EstadoInicial inicial,
                AcompanhamentoConfig config, Runnable aoEncerrar) {
            emissor = novo;
            novo.onTermination(() -> {
                synchronized (this) {
                    encerrado = true;
                    if (relogio != null) {
                        relogio.cancel();
                    }
                }
                aoEncerrar.run();
            });
            versaoVista = inicial.versao();
            novo.emit(new Mensagem.Estado(inicial.estado()));
            if (final_(inicial.estado().status())) {
                novo.complete();
                return;
            }
            pendentes.sort(Comparator.comparingLong(PedidoStatusAlterado::versao));
            for (var evento : pendentes) {
                if (encerrado) {
                    return;
                }
                entregar(evento);
            }
            pendentes.clear();
            if (!encerrado) {
                Duration intervalo = config.keepAlive();
                relogio = Multi.createFrom().ticks().startingAfter(intervalo).every(intervalo).subscribe().with(t -> pulso(config));
            }
        }

        private void entregar(PedidoStatusAlterado evento) {
            if (evento.versao() <= versaoVista) {
                return;
            }
            versaoVista = evento.versao();
            ultimoEvento = Instant.now();
            emissor.emit(new Mensagem.Transicao(evento.transicao()));
            if (final_(evento.statusNovo())) {
                emissor.complete();
            }
        }

        private synchronized void pulso(AcompanhamentoConfig config) {
            if (encerrado) {
                return;
            }
            if (Duration.between(ultimoEvento, Instant.now()).compareTo(config.tempoMaximo()) >= 0) {
                emissor.complete();
            } else {
                emissor.emit(Mensagem.KeepAlive.INSTANCIA);
            }
        }
    }
}
