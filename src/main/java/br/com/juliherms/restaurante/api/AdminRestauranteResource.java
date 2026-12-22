package br.com.juliherms.restaurante.api;

import br.com.juliherms.restaurante.application.RestauranteService;
import br.com.juliherms.shared.Pagina;
import br.com.juliherms.shared.StatusAprovacao;
import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import java.util.UUID;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("/admin/restaurantes")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("ADMIN")
@Tag(name = "Admin (restaurantes)", description = "O ADMIN aprova ou bloqueia restaurantes.")
public class AdminRestauranteResource {

    private final RestauranteService service;

    public AdminRestauranteResource(RestauranteService service) {
        this.service = service;
    }

    @GET
    @Operation(summary = "Lista os restaurantes de todos os status", description = "Paginada, com filtro opcional por status (inclusive PENDENTE_APROVACAO e BLOQUEADO).")
    public Pagina<RestauranteResponse> listar(
            @Parameter(description = "Filtra pelo status de aprovação.") @QueryParam("status") StatusAprovacao status,
            @Parameter(description = "Página, a partir de 0.") @QueryParam("page") @DefaultValue("0") @Min(0) int page,
            @Parameter(description = "Itens por página (de 1 a 100).") @QueryParam("size") @DefaultValue("20") @Min(1) @Max(Pagina.TAMANHO_MAXIMO) int size) {
        return service.listarParaAdmin(status, page, size).mapear(RestauranteResponse::de);
    }

    @PATCH
    @Path("/{codigo}/status")
    @Operation(summary = "Aprova ou bloqueia um restaurante", description = "PENDENTE_APROVACAO para ATIVO ou BLOQUEADO, e ATIVO e BLOQUEADO entre si; nunca volta a pendente. Bloquear fecha o restaurante e não cancela pedidos em andamento; só impede pedidos novos.")
    @APIResponse(responseCode = "200", description = "Status atualizado.", content = @Content(schema = @Schema(implementation = RestauranteResponse.class)))
    @APIResponse(responseCode = "404", description = "Restaurante inexistente.")
    @APIResponse(responseCode = "409", description = "O restaurante já está nesse status, ou a transição não é permitida (não volta a pendente).")
    public RestauranteResponse alterarStatus(@PathParam("codigo") UUID codigo, @NotNull(message = "Corpo da requisição é obrigatório") @Valid StatusRequest request) {
        return RestauranteResponse.de(service.alterarStatus(codigo, request.status()));
    }
}
