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
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.headers.Header;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("/entregadores")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Entregadores", description = "Cadastro do entregador e controle da própria disponibilidade. O entregador "
        + "nasce PENDENTE_APROVACAO e só recebe entregas depois de aprovado pelo ADMIN.")
public class EntregadorResource {

    private final EntregadorService service;

    private final JsonWebToken jwt;

    public EntregadorResource(EntregadorService service, JsonWebToken jwt) {
        this.service = service;
        this.jwt = jwt;
    }

    @POST
    @PermitAll
    @Operation(summary = "Cadastra um entregador",
            description = "Público. Cria o usuário com perfil ENTREGADOR (login só por senha, sem MFA) e o cadastro "
                    + "PENDENTE_APROVACAO. CPF e e-mail são únicos.")
    @APIResponse(responseCode = "201", description = "Entregador cadastrado.",
            headers = @Header(name = "Location", description = "Caminho do recurso criado.", schema = @Schema(type = SchemaType.STRING)),
            content = @Content(schema = @Schema(implementation = EntregadorResponse.class)))
    @APIResponse(responseCode = "409", description = "E-mail ou CPF já cadastrado; errors[] diz qual campo "
            + "(os dois, se ambos já existem).")
    public Response cadastrar(@NotNull(message = "Corpo da requisição é obrigatório") @Valid CadastrarEntregadorRequest request) {
        var entregador = service.cadastrar(request);
        return Response.created(URI.create("/entregadores/" + entregador.getCodigo()))
                .entity(EntregadorResponse.de(entregador)).build();
    }

    @PATCH
    @Path("/me/disponibilidade")
    @RolesAllowed("ENTREGADOR")
    @Operation(summary = "Liga ou desliga a disponibilidade do entregador",
            description = "Só um entregador ATIVO altera a disponibilidade. Só um entregador ATIVO e disponível lista e "
                    + "aceita entregas.")
    @APIResponse(responseCode = "200", description = "Disponibilidade atualizada.",
            content = @Content(schema = @Schema(implementation = EntregadorResponse.class)))
    @APIResponse(responseCode = "422", description = "O entregador ainda não foi aprovado (ou está bloqueado).")
    public EntregadorResponse disponibilidade(
            @NotNull(message = "Corpo da requisição é obrigatório") @Valid DisponibilidadeRequest request) {
        return EntregadorResponse.de(service.alterarDisponibilidade(UUID.fromString(jwt.getSubject()), request.disponivel()));
    }
}
