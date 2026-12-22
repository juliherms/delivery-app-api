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
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("/admin/entregadores")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("ADMIN")
@Tag(name = "Admin (entregadores)", description = "O ADMIN aprova ou bloqueia entregadores.")
public class AdminEntregadorResource {

    private final EntregadorService service;

    public AdminEntregadorResource(EntregadorService service) {
        this.service = service;
    }

    @PATCH
    @Path("/{codigo}/status")
    @Operation(summary = "Aprova ou bloqueia um entregador", description = "PENDENTE_APROVACAO para ATIVO ou BLOQUEADO, e ATIVO e BLOQUEADO entre si; nunca volta a pendente. Bloquear desliga a disponibilidade e impede aceites novos, sem cancelar as entregas em andamento.")
    @APIResponse(responseCode = "200", description = "Status atualizado.", content = @Content(schema = @Schema(implementation = EntregadorResponse.class)))
    @APIResponse(responseCode = "404", description = "Entregador inexistente.")
    @APIResponse(responseCode = "409", description = "O entregador já está nesse status, ou a transição não é permitida (não volta a pendente).")
    public EntregadorResponse alterarStatus(@PathParam("codigo") UUID codigo,
            @NotNull(message = "Corpo da requisição é obrigatório") @Valid StatusEntregadorRequest request) {
        return EntregadorResponse.de(service.alterarStatus(codigo, request.status()));
    }
}
