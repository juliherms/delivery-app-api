package br.com.juliherms.entrega.api;

import br.com.juliherms.entrega.application.EntregadorService;
import jakarta.annotation.security.PermitAll;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URI;

@Path("/entregadores")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class EntregadorResource {

    private final EntregadorService service;

    public EntregadorResource(EntregadorService service) {
        this.service = service;
    }

    @POST
    @PermitAll
    public Response cadastrar(@NotNull(message = "Corpo da requisição é obrigatório") @Valid CadastrarEntregadorRequest request) {
        var entregador = service.cadastrar(request);
        return Response.created(URI.create("/entregadores/" + entregador.getCodigo()))
                .entity(EntregadorResponse.de(entregador)).build();
    }
}
