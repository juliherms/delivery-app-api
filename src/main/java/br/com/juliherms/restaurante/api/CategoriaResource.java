package br.com.juliherms.restaurante.api;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.headers.Header;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import br.com.juliherms.restaurante.application.CardapioService;
import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.eclipse.microprofile.jwt.JsonWebToken;

@Path("/restaurantes/me/categorias")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("RESTAURANTE")
@Tag(name = "Cardápio do restaurante", description = "Categorias e produtos do cardápio; só o dono do restaurante altera "
        + "o próprio cardápio (perfil RESTAURANTE).")
public class CategoriaResource {

    private final CardapioService service;
    private final JsonWebToken jwt;

    public CategoriaResource(CardapioService service, JsonWebToken jwt) {
        this.service = service;
        this.jwt = jwt;
    }

    @POST
    @Operation(summary = "Cria uma categoria do cardápio")
    @APIResponse(responseCode = "201", description = "Categoria criada.", headers = @Header(name = "Location", description = "Caminho do recurso criado.", schema = @Schema(type = SchemaType.STRING)),
            content = @Content(schema = @Schema(implementation = CategoriaResponse.class)))
    @APIResponse(responseCode = "409", description = "Já existe uma categoria com esse nome.")
    public Response criar(@NotNull(message = "Corpo da requisição é obrigatório") @Valid CategoriaRequest request) {
        var categoria = service.criarCategoria(dono(), request);
        return Response.created(URI.create("/restaurantes/me/categorias/" + categoria.getCodigo()))
                .entity(CategoriaResponse.de(categoria)).build();
    }

    @GET
    @Operation(summary = "Lista as categorias do restaurante")
    public List<CategoriaResponse> listar() {
        return service.listarCategorias(dono()).stream().map(CategoriaResponse::de).toList();
    }

    @PUT
    @Path("/{codigo}")
    @Operation(summary = "Atualiza uma categoria")
    @APIResponse(responseCode = "200", description = "Categoria atualizada.",
            content = @Content(schema = @Schema(implementation = CategoriaResponse.class)))
    @APIResponse(responseCode = "409", description = "Já existe uma categoria com esse nome.")
    public CategoriaResponse atualizar(@PathParam("codigo") UUID codigo, @NotNull(message = "Corpo da requisição é obrigatório") @Valid CategoriaRequest request) {
        return CategoriaResponse.de(service.atualizarCategoria(dono(), codigo, request));
    }

    @DELETE
    @Path("/{codigo}")
    @Operation(summary = "Apaga uma categoria vazia")
    @APIResponse(responseCode = "204", description = "Categoria apagada.")
    @APIResponse(responseCode = "422", description = "A categoria tem produtos; apague ou mova os produtos antes.")
    public void apagar(@PathParam("codigo") UUID codigo) {
        service.apagarCategoria(dono(), codigo);
    }

    private UUID dono() {
        return UUID.fromString(jwt.getSubject());
    }
}
