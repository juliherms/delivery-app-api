package br.com.juliherms.pedido.api;

import org.eclipse.microprofile.openapi.annotations.media.Schema;
import br.com.juliherms.pedido.domain.Ator;
import br.com.juliherms.pedido.domain.StatusPedido;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Evento de acompanhamento: uma transição de status. Só o perfil de quem alterou, nunca ids nem emails. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TransicaoResponse(
        @Schema(description = "Código do pedido.") UUID codigo,
        @Schema(description = "Status antes da transição.", examples = "EM_PREPARO") StatusPedido statusAnterior,
        @Schema(description = "Status depois da transição.", examples = "PRONTO_PARA_RETIRADA") StatusPedido statusNovo,
        @Schema(description = "Perfil de quem alterou (nunca id nem e-mail).", examples = "RESTAURANTE") Ator alteradoPor,
        @Schema(description = "Motivo; só em cancelamento, recusa e desistência.") String motivo,
        @Schema(description = "Instante da transição.") OffsetDateTime alteradoEm,
        @Schema(description = "Entregador, a partir de ENTREGADOR_ATRIBUIDO: só nome e veículo.")
        PedidoResponse.EntregadorRef entregador) {
}
