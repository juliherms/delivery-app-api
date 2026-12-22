package br.com.juliherms.entrega.api;

import br.com.juliherms.entrega.application.EntregaService;
import br.com.juliherms.pedido.domain.StatusPedido;
import br.com.juliherms.shared.Pagina;
import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import java.util.UUID;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("/entregas")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("ENTREGADOR")
@Tag(name = "Entregas", description = "O entregador vê as entregas disponíveis, aceita, retira, entrega ou desiste. "
        + "Pode ter várias entregas ativas ao mesmo tempo. Só o entregador atribuído mexe na entrega: para outro, "
        + "ela não existe (404).")
public class EntregaResource {

    private final EntregaService service;
    private final JsonWebToken jwt;

    public EntregaResource(EntregaService service, JsonWebToken jwt) {
        this.service = service;
        this.jwt = jwt;
    }

    @GET
    @Path("/disponiveis")
    @Operation(summary = "Lista as entregas disponíveis",
            description = "Pedidos PRONTO_PARA_RETIRADA, para o entregador escolher. Mostra só o restaurante (nome e "
                    + "endereço), o bairro e a cidade da entrega, a taxa e a forma de pagamento. Nome e telefone do "
                    + "cliente, endereço completo e troco só aparecem depois do aceite. Exige entregador ATIVO e disponível.")
    @APIResponse(responseCode = "200", description = "Página de entregas disponíveis.")
    @APIResponse(responseCode = "422", description = "O entregador não está aprovado ou não está disponível.")
    public Pagina<EntregaDisponivelResponse> disponiveis(
            @Parameter(description = "Página, a partir de 0.") @QueryParam("page") @DefaultValue("0") @Min(0) int page,
            @Parameter(description = "Itens por página (de 1 a 100).")
            @QueryParam("size") @DefaultValue("20") @Min(1) @Max(Pagina.TAMANHO_MAXIMO) int size) {
        return service.disponiveis(usuario(), page, size);
    }

    @GET
    @Path("/minhas")
    @Operation(summary = "Lista as entregas do próprio entregador",
            description = "Inclui as que foram canceladas depois do aceite. Não exige entregador disponível: um "
                    + "entregador bloqueado ainda enxerga o que reservou.")
    public Pagina<EntregaResponse> minhas(
            @Parameter(description = "Filtra pelo status do pedido.") @QueryParam("status") StatusPedido status,
            @Parameter(description = "Página, a partir de 0.") @QueryParam("page") @DefaultValue("0") @Min(0) int page,
            @Parameter(description = "Itens por página (de 1 a 100).")
            @QueryParam("size") @DefaultValue("20") @Min(1) @Max(Pagina.TAMANHO_MAXIMO) int size) {
        return service.minhas(usuario(), status, page, size);
    }

    @GET
    @Path("/{codigo}")
    @Operation(summary = "Consulta uma entrega do entregador",
            description = "Endereço completo, nome e telefone do cliente, troco e histórico. Nunca CPF nem e-mail.")
    @APIResponse(responseCode = "200", description = "Detalhe da entrega.",
            content = @Content(schema = @Schema(implementation = EntregaResponse.class)))
    @APIResponse(responseCode = "404", description = "Entrega inexistente ou de outro entregador.")
    public EntregaResponse detalhe(@PathParam("codigo") UUID codigo) {
        return service.detalhe(usuario(), codigo);
    }

    @POST
    @Path("/{codigo}/aceitar")
    @Operation(summary = "Aceita uma entrega disponível",
            description = "Reserva o pedido (PRONTO_PARA_RETIRADA para ENTREGADOR_ATRIBUIDO). Se dois entregadores "
                    + "aceitam ao mesmo tempo, só um recebe 200 e o outro, 409. Sem retirar em 15 minutos, a reserva expira.")
    @APIResponse(responseCode = "200", description = "Entrega reservada para o entregador.",
            content = @Content(schema = @Schema(implementation = EntregaResponse.class)))
    @APIResponse(responseCode = "404", description = "Entrega inexistente.")
    @APIResponse(responseCode = "409", description = "A entrega não está mais disponível (outro entregador aceitou ou o "
            + "status mudou).")
    @APIResponse(responseCode = "422", description = "O entregador não está aprovado ou não está disponível.")
    public EntregaResponse aceitar(@PathParam("codigo") UUID codigo) {
        return service.aceitar(usuario(), codigo);
    }

    @POST
    @Path("/{codigo}/retirar")
    @Operation(summary = "Registra a retirada no restaurante",
            description = "ENTREGADOR_ATRIBUIDO para SAIU_PARA_ENTREGA. Um entregador bloqueado conclui o que já reservou.")
    @APIResponse(responseCode = "200", description = "Entrega a caminho do cliente.",
            content = @Content(schema = @Schema(implementation = EntregaResponse.class)))
    @APIResponse(responseCode = "404", description = "Entrega inexistente ou de outro entregador.")
    @APIResponse(responseCode = "409", description = "O status atual não permite retirar.")
    public EntregaResponse retirar(@PathParam("codigo") UUID codigo) {
        return service.retirar(usuario(), codigo);
    }

    @POST
    @Path("/{codigo}/entregue")
    @Operation(summary = "Registra a entrega ao cliente",
            description = "SAIU_PARA_ENTREGA para ENTREGUE. O pagamento em dinheiro pendente passa a PAGO.")
    @APIResponse(responseCode = "200", description = "Pedido entregue.",
            content = @Content(schema = @Schema(implementation = EntregaResponse.class)))
    @APIResponse(responseCode = "404", description = "Entrega inexistente ou de outro entregador.")
    @APIResponse(responseCode = "409", description = "O status atual não permite entregar.")
    public EntregaResponse entregue(@PathParam("codigo") UUID codigo) {
        return service.entregar(usuario(), codigo);
    }

    /** O corpo é opcional: sem ele, a desistência fica sem motivo. */
    @POST
    @Path("/{codigo}/desistir")
    @Operation(summary = "Desiste de uma entrega ainda não retirada",
            description = "ENTREGADOR_ATRIBUIDO volta a PRONTO_PARA_RETIRADA e o pedido perde o vínculo com o entregador. "
                    + "O corpo é opcional: sem ele a desistência fica sem motivo.")
    @APIResponse(responseCode = "200", description = "Entrega devolvida à lista de disponíveis.",
            content = @Content(schema = @Schema(implementation = EntregaResponse.class)))
    @APIResponse(responseCode = "404", description = "Entrega inexistente ou de outro entregador.")
    @APIResponse(responseCode = "409", description = "O status atual não permite desistir (por exemplo, já retirada).")
    public EntregaResponse desistir(@PathParam("codigo") UUID codigo, @Valid DesistenciaRequest request) {
        return service.desistir(usuario(), codigo, request == null ? null : request.motivo());
    }

    private UUID usuario() {
        return UUID.fromString(jwt.getSubject());
    }
}
