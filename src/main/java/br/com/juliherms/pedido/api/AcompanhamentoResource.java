package br.com.juliherms.pedido.api;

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
