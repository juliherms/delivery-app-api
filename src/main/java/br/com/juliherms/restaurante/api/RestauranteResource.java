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
import br.com.juliherms.restaurante.application.RestauranteService;
import br.com.juliherms.shared.Pagina;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.util.UUID;
import org.eclipse.microprofile.jwt.JsonWebToken;

@Path("/restaurantes")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Restaurantes", description = "Cadastro, busca pública e dados do próprio restaurante (perfil RESTAURANTE).")
public class RestauranteResource {

    private final RestauranteService service;
    private final CardapioService cardapio;
    private final JsonWebToken jwt;

    public RestauranteResource(RestauranteService service, CardapioService cardapio, JsonWebToken jwt) {
        this.service = service;
        this.cardapio = cardapio;
        this.jwt = jwt;
    }

    @POST
    @PermitAll
    @Operation(summary = "Cadastra um restaurante e o seu dono",
            description = "O restaurante nasce PENDENTE_APROVACAO e só aparece na busca pública depois que o admin o aprova "
                    + "(ATIVO). O dono já pode montar o cardápio, mas não pode abrir o restaurante antes da aprovação.")
    @APIResponse(responseCode = "201", description = "Restaurante e dono criados.", headers = @Header(name = "Location", description = "Caminho do recurso criado.", schema = @Schema(type = SchemaType.STRING)),
            content = @Content(schema = @Schema(implementation = RestauranteResponse.class)))
    @APIResponse(responseCode = "409", description = "E-mail ou CNPJ já cadastrado; errors[] diz qual campo "
            + "(os dois, se ambos já existem).")
    public Response cadastrar(@NotNull(message = "Corpo da requisição é obrigatório") @Valid CadastrarRestauranteRequest request) {
        var restaurante = service.cadastrar(request);
        return Response.created(URI.create("/restaurantes/" + restaurante.getCodigo()))
                .entity(RestauranteResponse.de(restaurante)).build();
    }

    @GET
    @PermitAll
    @Operation(summary = "Busca restaurantes ativos",
            description = "Lista só restaurantes ATIVO, inclusive os fechados (campo aberto), ordenados por nome. Os filtros "
                    + "nome e cidade são do tipo \"contém\", sem diferenciar maiúsculas nem acentos.")
    public Pagina<RestauranteResumoResponse> listar(
            @Parameter(description = "Parte do nome do restaurante.") @QueryParam("nome") String nome,
            @Parameter(description = "Parte do nome da cidade do restaurante.") @QueryParam("cidade") String cidade,
            @Parameter(description = "Página, a partir de 0.") @QueryParam("page") @DefaultValue("0") @Min(0) int page,
            @Parameter(description = "Itens por página (de 1 a 100).")
            @QueryParam("size") @DefaultValue("20") @Min(1) @Max(Pagina.TAMANHO_MAXIMO) int size) {
        return service.pesquisarAtivos(nome, cidade, page, size).mapear(RestauranteResumoResponse::de);
    }

    @GET
    @Path("/{codigo}/cardapio")
    @PermitAll
    @Operation(summary = "Mostra o cardápio do restaurante, agrupado por categoria",
            description = "Categorias na ordem de exibição, só com os produtos disponíveis.")
    @APIResponse(responseCode = "200", description = "Categorias com os produtos disponíveis.",
            content = @Content(schema = @Schema(implementation = CardapioResponse.class)))
    @APIResponse(responseCode = "404", description = "Restaurante inexistente ou que não está ATIVO.")
    public CardapioResponse cardapio(@PathParam("codigo") UUID codigo) {
        return cardapio.cardapio(codigo);
    }

    @GET
    @Path("/me")
    @RolesAllowed("RESTAURANTE")
    @Operation(summary = "Consulta o restaurante do dono autenticado")
    public RestauranteResponse me() {
        return RestauranteResponse.de(service.buscarDoDono(dono()));
    }

    @PATCH
    @Path("/me/abertura")
    @RolesAllowed("RESTAURANTE")
    @Operation(summary = "Abre ou fecha o restaurante")
    @APIResponse(responseCode = "200", description = "Restaurante com o novo estado de abertura.",
            content = @Content(schema = @Schema(implementation = RestauranteResponse.class)))
    @APIResponse(responseCode = "422", description = "Só um restaurante ATIVO pode ser aberto.")
    public RestauranteResponse abertura(@NotNull(message = "Corpo da requisição é obrigatório") @Valid AberturaRequest request) {
        return RestauranteResponse.de(service.alterarAbertura(dono(), request.aberto()));
    }

    private UUID dono() {
        return UUID.fromString(jwt.getSubject());
    }
}
