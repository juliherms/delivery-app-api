package br.com.juliherms.pagamento.application;

import br.com.juliherms.shared.NegocioException;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.OffsetDateTime;
import org.jboss.logging.Logger;

/** Job que aprova (após ~10s) ou expira (após 15 min) os PIX pendentes. Desligado no perfil de teste. */
@ApplicationScoped
public class PixScheduler {

    private static final Logger LOG = Logger.getLogger(PixScheduler.class);

    private final PagamentoService pagamentos;

    public PixScheduler(PagamentoService pagamentos) {
        this.pagamentos = pagamentos;
    }

    @Scheduled(every = "${delivery.pix-job.intervalo:5s}", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void processar() {
        var agora = OffsetDateTime.now();
        for (var codigo : pagamentos.codigosPixPendentes()) {
            try {
                pagamentos.processarPix(codigo, agora);
            } catch (NegocioException e) {
                // conflito com cancelamento ou simulação: o outro venceu; reavalia no próximo ciclo
                LOG.debugf("PIX %s ignorado neste ciclo: %s", codigo, e.getMessage());
            } catch (RuntimeException e) {
                LOG.errorf(e, "Falha ao processar PIX %s", codigo);
            }
        }
    }
}
