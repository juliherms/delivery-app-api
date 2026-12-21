package br.com.juliherms.pedido.api;

import br.com.juliherms.pedido.domain.Ator;
import br.com.juliherms.pedido.domain.StatusPedido;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Evento de acompanhamento: uma transição de status. Só o perfil de quem alterou, nunca ids nem emails. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TransicaoResponse(UUID codigo, StatusPedido statusAnterior, StatusPedido statusNovo, Ator alteradoPor,
        String motivo, OffsetDateTime alteradoEm, PedidoResponse.EntregadorRef entregador) {
}
