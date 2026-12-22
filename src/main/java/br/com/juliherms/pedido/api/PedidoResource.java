package br.com.juliherms.pedido.api;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.headers.Header;
import org.eclipse.microprofile.openapi.annotations.media.ExampleObject;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import br.com.juliherms.pedido.application.PedidoService;
import br.com.juliherms.pedido.domain.StatusPedido;
import br.com.juliherms.shared.Pagina;
import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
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

@Path("/pedidos")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("CLIENTE")
@Tag(name = "Pedidos (cliente)", description = "O cliente faz pedidos, consulta o andamento e cancela antes de o restaurante "
        + "aceitar. Só o cliente dono vê o pedido: o de outro cliente responde 404.")
public class PedidoResource {

    private final PedidoService service;
    private final JsonWebToken jwt;

    public PedidoResource(PedidoService service, JsonWebToken jwt) {
        this.service = service;
        this.jwt = jwt;
    }

    @POST
    @Operation(summary = "Cria um pedido e o pagamento",
            description = "Todos os itens são de um único restaurante, que precisa estar ATIVO e aberto. O preço é sempre o "
                    + "do cadastro do produto, nunca o enviado. O endereço de entrega é opcional: sem ele vale o primeiro "
                    + "endereço do cliente. Dinheiro e cartão aprovado nascem CONFIRMADO; PIX nasce AGUARDANDO_PAGAMENTO com "
                    + "o código copia-e-cola e é confirmado em poucos segundos (simulado). Cartão terminado em 0000 é "
                    + "recusado: a resposta é 201 com o pedido já CANCELADO e o pagamento RECUSADO. Não há idempotência: "
                    + "enviar duas vezes cria dois pedidos.")
    @RequestBody(required = true, content = @Content(mediaType = MediaType.APPLICATION_JSON,
            schema = @Schema(implementation = CriarPedidoRequest.class), examples = {
                    @ExampleObject(name = "dinheiro", summary = "Dinheiro na entrega, com troco e endereço próprio", value = """
                            {
                              "restauranteCodigo": "3f2b8c1e-5a4d-4e8b-9c3a-1d2e3f4a5b6c",
                              "formaPagamento": "DINHEIRO",
                              "itens": [
                                {"produtoCodigo": "7a9d1c2b-3e4f-4a5b-8c6d-0e1f2a3b4c5d", "quantidade": 2, "observacao": "Sem cebola"}
                              ],
                              "enderecoEntrega": {"logradouro": "Rua das Flores", "numero": "123", "complemento": "Apto 45",
                                "bairro": "Centro", "cidade": "São Paulo", "uf": "SP", "cep": "01001-000"},
                              "trocoPara": 100.00
                            }"""),
                    @ExampleObject(name = "pix", summary = "PIX (simulado), no primeiro endereço do cliente", value = """
                            {
                              "restauranteCodigo": "3f2b8c1e-5a4d-4e8b-9c3a-1d2e3f4a5b6c",
                              "formaPagamento": "PIX",
                              "itens": [
                                {"produtoCodigo": "7a9d1c2b-3e4f-4a5b-8c6d-0e1f2a3b4c5d", "quantidade": 1},
                                {"produtoCodigo": "5b6c7d8e-9f0a-4b1c-a2d3-e4f5a6b7c8d9", "quantidade": 3}
                              ]
                            }"""),
                    @ExampleObject(name = "cartao", summary = "Cartão de crédito (simulado; final 0000 é recusado)", value = """
                            {
                              "restauranteCodigo": "3f2b8c1e-5a4d-4e8b-9c3a-1d2e3f4a5b6c",
                              "formaPagamento": "CARTAO_CREDITO",
                              "itens": [
                                {"produtoCodigo": "7a9d1c2b-3e4f-4a5b-8c6d-0e1f2a3b4c5d", "quantidade": 1}
                              ],
                              "cartao": {"numero": "4111111111111111", "validade": "12/2030", "cvv": "123", "titular": "MARIA DA SILVA"}
                            }""")}))
    @APIResponse(responseCode = "201", description = "Pedido criado (inclusive o cartão recusado, já CANCELADO).", headers = @Header(name = "Location", description = "Caminho do recurso criado.", schema = @Schema(type = SchemaType.STRING)),
            content = @Content(schema = @Schema(implementation = PedidoResponse.class)))
    @APIResponse(responseCode = "404", description = "Restaurante (inexistente ou não ATIVO) ou produto não encontrado.")
    @APIResponse(responseCode = "422", description = "Restaurante fechado; produto indisponível ou de outro restaurante; "
            + "troco menor que o total ou informado fora do dinheiro.")
    public Response criar(@NotNull(message = "Corpo da requisição é obrigatório") @Valid CriarPedidoRequest request) {
        var pedido = service.criar(usuario(), request);
        return Response.created(URI.create("/pedidos/" + pedido.codigo())).entity(pedido).build();
    }

    @GET
    @Operation(summary = "Lista os pedidos do cliente",
            description = "Paginada, do pedido mais novo para o mais antigo.")
    public Pagina<PedidoResumoResponse> listar(
            @Parameter(description = "Filtra pelo status do pedido.") @QueryParam("status") StatusPedido status,
            @Parameter(description = "Página, a partir de 0.") @QueryParam("page") @DefaultValue("0") @Min(0) int page,
            @Parameter(description = "Itens por página (de 1 a 100).")
            @QueryParam("size") @DefaultValue("20") @Min(1) @Max(Pagina.TAMANHO_MAXIMO) int size) {
        return service.listarDoCliente(usuario(), status, page, size);
    }

    @GET
    @Path("/{codigo}")
    @Operation(summary = "Consulta um pedido do cliente")
    @APIResponse(responseCode = "200", description = "Pedido com itens, endereço, valores e pagamento.",
            content = @Content(schema = @Schema(implementation = PedidoResponse.class)))
    @APIResponse(responseCode = "404", description = "Pedido inexistente ou de outro cliente.")
    public PedidoResponse detalhe(@PathParam("codigo") UUID codigo) {
        return service.detalheDoCliente(usuario(), codigo);
    }

    @GET
    @Path("/{codigo}/status")
    @Operation(summary = "Consulta o status atual e o histórico do pedido",
            description = "É a fonte de verdade do andamento; o acompanhamento em tempo real (SSE) é só uma conveniência.")
    @APIResponse(responseCode = "200", description = "Status atual, entregador (quando há) e histórico de transições.",
            content = @Content(schema = @Schema(implementation = StatusPedidoResponse.class)))
    @APIResponse(responseCode = "404", description = "Pedido inexistente ou de outro cliente.")
    public StatusPedidoResponse status(@PathParam("codigo") UUID codigo) {
        return service.statusDoCliente(usuario(), codigo);
    }

    @POST
    @Path("/{codigo}/cancelar")
    @Operation(summary = "Cancela o pedido",
            description = "Só enquanto o pedido está AGUARDANDO_PAGAMENTO ou CONFIRMADO, isto é, antes de o restaurante "
                    + "aceitar. O motivo é obrigatório e fica visível no histórico. Pagamento aprovado é estornado.")
    @APIResponse(responseCode = "200", description = "Pedido cancelado.",
            content = @Content(schema = @Schema(implementation = PedidoResponse.class)))
    @APIResponse(responseCode = "404", description = "Pedido inexistente ou de outro cliente.")
    @APIResponse(responseCode = "409", description = "O status atual não permite cancelar (o restaurante já aceitou, ou "
            + "o pedido já foi entregue ou cancelado), ou o pedido foi alterado por outra operação.")
    public PedidoResponse cancelar(@PathParam("codigo") UUID codigo,
            @NotNull(message = "Corpo da requisição é obrigatório") @Valid MotivoRequest request) {
        return service.cancelarComoCliente(usuario(), codigo, request.motivo());
    }

    private UUID usuario() {
        return UUID.fromString(jwt.getSubject());
    }
}
