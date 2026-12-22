package br.com.juliherms.pedido.api;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import br.com.juliherms.pedido.application.AcompanhamentoService;
import br.com.juliherms.pedido.application.Mensagem;
import io.smallrye.common.annotation.Blocking;
import io.smallrye.mutiny.Multi;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.sse.OutboundSseEvent;
import jakarta.ws.rs.sse.Sse;
import java.util.UUID;
import org.eclipse.microprofile.jwt.JsonWebToken;

/** Acompanhamento em tempo real (SSE). Autenticação só por Authorization: Bearer; só o cliente dono do pedido. */
@Path("/pedidos")
@RolesAllowed("CLIENTE")
@Tag(name = "Acompanhamento", description = "Acompanhamento do pedido em tempo real por SSE (Server-Sent Events).")
public class AcompanhamentoResource {

    private final AcompanhamentoService service;
    private final JsonWebToken jwt;

    public AcompanhamentoResource(AcompanhamentoService service, JsonWebToken jwt) {
        this.service = service;
        this.jwt = jwt;
    }

    @GET
    @Path("/{codigo}/acompanhamento")
    @Produces(MediaType.SERVER_SENT_EVENTS)
    @Blocking
    @Operation(summary = "Acompanha o pedido em tempo real (SSE)")
    @APIResponse(responseCode = "200", description = "Fluxo text/event-stream. Todo evento se chama status e traz JSON. Ao "
            + "conectar, o primeiro evento é o estado atual do pedido (EstadoAtualResponse); depois vem um evento por "
            + "transição de status (TransicaoResponse: statusAnterior, statusNovo, alteradoPor, motivo, alteradoEm e, a "
            + "partir da atribuição, o entregador com nome e veículo). Linhas de comentário \": keep-alive\" mantêm a "
            + "conexão aberta. O servidor fecha o stream quando o pedido chega a ENTREGUE ou CANCELADO (se já estiver "
            + "finalizado, envia o estado e fecha). Autentica só por Authorization: Bearer, nunca por ?token=. O stream é em "
            + "memória por instância: GET /pedidos/{codigo}/status continua sendo a fonte de verdade.",
            content = @Content(mediaType = MediaType.SERVER_SENT_EVENTS,
                    schema = @Schema(oneOf = {EstadoAtualResponse.class, TransicaoResponse.class})))
    @APIResponse(responseCode = "404", description = "Pedido inexistente ou de outro cliente.")
    public Multi<OutboundSseEvent> acompanhar(@PathParam("codigo") UUID codigo, @Context Sse sse) {
        return service.acompanhar(UUID.fromString(jwt.getSubject()), codigo).map(m -> switch (m) {
            case Mensagem.Estado e -> evento(sse, e.dados());
            case Mensagem.Transicao t -> evento(sse, t.dados());
            case Mensagem.KeepAlive k -> sse.newEventBuilder().comment("keep-alive").build();
        });
    }

    private static OutboundSseEvent evento(Sse sse, Object dados) {
        return sse.newEventBuilder().name("status").mediaType(MediaType.APPLICATION_JSON_TYPE).data(dados).build();
    }
}
