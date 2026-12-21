package br.com.juliherms.pedido.application;

import br.com.juliherms.shared.NegocioException;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.OffsetDateTime;
import org.jboss.logging.Logger;

/** Job que devolve à lista as reservas de entrega não retiradas dentro do prazo. */
@ApplicationScoped
public class ReservaScheduler {

    private static final Logger LOG = Logger.getLogger(ReservaScheduler.class);

    private final PedidoService pedidos;
    private final ReservaConfig config;

    public ReservaScheduler(PedidoService pedidos, ReservaConfig config) {
        this.pedidos = pedidos;
        this.config = config;
    }

    @Scheduled(every = "${delivery.reserva-job.intervalo:30s}", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void processar() {
        var agora = OffsetDateTime.now();
        for (var codigo : pedidos.codigosComReservaVencida(agora, config.validade())) {
            try {
                pedidos.liberarReservaExpirada(codigo, agora, config.validade());
            } catch (NegocioException e) {
                // a retirada (ou o cancelamento) venceu a corrida: segue como está
                LOG.debugf("Reserva do pedido %s ignorada neste ciclo: %s", codigo, e.getMessage());
            } catch (RuntimeException e) {
                LOG.errorf(e, "Falha ao liberar a reserva do pedido %s", codigo);
            }
        }
    }
}
