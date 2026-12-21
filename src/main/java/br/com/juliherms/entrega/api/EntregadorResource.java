package br.com.juliherms.entrega.api;

import br.com.juliherms.entrega.application.EntregadorService;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.util.UUID;
import org.eclipse.microprofile.jwt.JsonWebToken;

@Path("/entregadores")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class EntregadorResource {

    private final EntregadorService service;

    private final JsonWebToken jwt;

    public EntregadorResource(EntregadorService service, JsonWebToken jwt) {
        this.service = service;
        this.jwt = jwt;
    }

    @POST
    @PermitAll
    public Response cadastrar(@NotNull(message = "Corpo da requisição é obrigatório") @Valid CadastrarEntregadorRequest request) {
        var entregador = service.cadastrar(request);
        return Response.created(URI.create("/entregadores/" + entregador.getCodigo()))
                .entity(EntregadorResponse.de(entregador)).build();
    }

    @PATCH
    @Path("/me/disponibilidade")
    @RolesAllowed("ENTREGADOR")
    public EntregadorResponse disponibilidade(
            @NotNull(message = "Corpo da requisição é obrigatório") @Valid DisponibilidadeRequest request) {
        return EntregadorResponse.de(service.alterarDisponibilidade(UUID.fromString(jwt.getSubject()), request.disponivel()));
    }
}
