package br.com.juliherms.restaurante.api;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.headers.Header;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import br.com.juliherms.restaurante.application.CardapioService;
import br.com.juliherms.shared.Pagina;
import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.util.UUID;
import org.eclipse.microprofile.jwt.JsonWebToken;

@Path("/restaurantes/me/produtos")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("RESTAURANTE")
@Tag(name = "Cardápio do restaurante")
public class ProdutoResource {

    private final CardapioService service;
    private final JsonWebToken jwt;

    public ProdutoResource(CardapioService service, JsonWebToken jwt) {
        this.service = service;
        this.jwt = jwt;
    }

    @POST
    @Operation(summary = "Cria um produto em uma categoria",
            description = "O preço vai de 0,01 a 99.999.999,99; o nome é único dentro da categoria. Sem o campo disponivel, "
                    + "o produto nasce disponível.")
    @APIResponse(responseCode = "201", description = "Produto criado.", headers = @Header(name = "Location", description = "Caminho do recurso criado.", schema = @Schema(type = SchemaType.STRING)),
            content = @Content(schema = @Schema(implementation = ProdutoResponse.class)))
    @APIResponse(responseCode = "404", description = "Categoria não encontrada (ou de outro restaurante).")
    @APIResponse(responseCode = "409", description = "Já existe um produto com esse nome na categoria.")
    public Response criar(@NotNull(message = "Corpo da requisição é obrigatório") @Valid ProdutoRequest request) {
        var produto = service.criarProduto(dono(), request);
        return Response.created(URI.create("/restaurantes/me/produtos/" + produto.getCodigo()))
                .entity(ProdutoResponse.de(produto)).build();
    }

    /** Lista todos os produtos do dono, inclusive os indisponíveis. */
    @GET
    @Operation(summary = "Lista os produtos do restaurante, inclusive os indisponíveis")
    public Pagina<ProdutoResponse> listar(
            @Parameter(description = "Filtra pelo código de uma categoria do restaurante.")
            @QueryParam("categoria") UUID categoria,
            @Parameter(description = "Página, a partir de 0.") @QueryParam("page") @DefaultValue("0") @Min(0) int page,
            @Parameter(description = "Itens por página (de 1 a 100).")
            @QueryParam("size") @DefaultValue("20") @Min(1) @Max(Pagina.TAMANHO_MAXIMO) int size) {
        return service.listarProdutos(dono(), categoria, page, size).mapear(ProdutoResponse::de);
    }

    @PUT
    @Path("/{codigo}")
    @Operation(summary = "Atualiza um produto",
            description = "Sem o campo disponivel, o valor atual é mantido.")
    @APIResponse(responseCode = "200", description = "Produto atualizado.",
            content = @Content(schema = @Schema(implementation = ProdutoResponse.class)))
    @APIResponse(responseCode = "404", description = "Produto (ou a categoria de destino) não encontrado.")
    @APIResponse(responseCode = "409", description = "Já existe um produto com esse nome na categoria.")
    public ProdutoResponse atualizar(@PathParam("codigo") UUID codigo, @NotNull(message = "Corpo da requisição é obrigatório") @Valid ProdutoRequest request) {
        return ProdutoResponse.de(service.atualizarProduto(dono(), codigo, request));
    }

    @DELETE
    @Path("/{codigo}")
    @Operation(summary = "Apaga um produto",
            description = "O produto é apagado de vez; pedidos antigos mantêm a cópia do nome e do preço.")
    @APIResponse(responseCode = "204", description = "Produto apagado.")
    public void apagar(@PathParam("codigo") UUID codigo) {
        service.apagarProduto(dono(), codigo);
    }

    private UUID dono() {
        return UUID.fromString(jwt.getSubject());
    }
}
