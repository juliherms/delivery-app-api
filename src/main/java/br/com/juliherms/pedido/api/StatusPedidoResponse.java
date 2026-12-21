package br.com.juliherms.pedido.api;

import br.com.juliherms.pedido.domain.Ator;
import br.com.juliherms.pedido.domain.HistoricoStatusPedido;
import br.com.juliherms.pedido.domain.Pedido;
import br.com.juliherms.pedido.domain.StatusPedido;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Status atual e histórico em ordem cronológica. Só o perfil de quem alterou é exposto, nunca ids nem emails. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record StatusPedidoResponse(UUID codigo, StatusPedido status, PedidoResponse.EntregadorRef entregador,
        List<Historico> historico) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Historico(StatusPedido statusAnterior, StatusPedido statusNovo, Ator alteradoPor,
            OffsetDateTime alteradoEm, String motivo) {
    }

    public static StatusPedidoResponse de(Pedido p) {
        return new StatusPedidoResponse(p.getCodigo(), p.getStatus(), PedidoResponse.EntregadorRef.de(p), p.getHistorico().stream().map(StatusPedidoResponse::item).toList());
    }

    private static Historico item(HistoricoStatusPedido h) {
        return new Historico(h.getStatusAnterior(), h.getStatusNovo(), h.getAlteradoPor(), h.getAlteradoEm(), h.getMotivo());
    }
}
