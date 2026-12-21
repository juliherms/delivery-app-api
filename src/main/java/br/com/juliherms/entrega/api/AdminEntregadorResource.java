package br.com.juliherms.entrega.api;

import br.com.juliherms.entrega.application.EntregadorService;
import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.UUID;

@Path("/admin/entregadores")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("ADMIN")
public class AdminEntregadorResource {

    private final EntregadorService service;

    public AdminEntregadorResource(EntregadorService service) {
        this.service = service;
    }

    @PATCH
    @Path("/{codigo}/status")
    public EntregadorResponse alterarStatus(@PathParam("codigo") UUID codigo,
            @NotNull(message = "Corpo da requisição é obrigatório") @Valid StatusEntregadorRequest request) {
        return EntregadorResponse.de(service.alterarStatus(codigo, request.status()));
    }
}
