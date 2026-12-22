package br.com.juliherms.pedido.api;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import br.com.juliherms.pedido.application.PedidoService;
import io.quarkus.arc.profile.IfBuildProfile;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.SecurityContext;
import jakarta.ws.rs.core.Context;
import java.util.UUID;
import org.eclipse.microprofile.jwt.JsonWebToken;

/**
 * Confirma um PIX na hora, sem esperar o job. Só existe nos perfis dev e test: nos demais o bean não é criado
 * e a rota responde 404.
 */
@IfBuildProfile(anyOf = {"dev", "test"})
@Path("/pagamentos")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed({"CLIENTE", "ADMIN"})
@Tag(name = "Pagamentos", description = "Pagamento simulado (PIX e cartão não passam por gateway real).")
public class PagamentoSimulacaoResource {

    private final PedidoService service;
    private final JsonWebToken jwt;

    public PagamentoSimulacaoResource(PedidoService service, JsonWebToken jwt) {
        this.service = service;
        this.jwt = jwt;
    }

    @POST
    @Path("/{codigo}/simular-confirmacao")
    @Operation(summary = "Confirma na hora um PIX pendente (só em dev e test)",
            description = "Aprova o PIX sem esperar o job de aprovação automática, e o pedido passa a CONFIRMADO. A rota só "
                    + "existe nos perfis dev e test: nos demais responde 404. Pode chamar o cliente dono do pedido ou o ADMIN. "
                    + "O parâmetro de caminho é o codigo do pagamento (campo pagamento.codigo do pedido).")
    @APIResponse(responseCode = "200", description = "Pedido com o pagamento aprovado.",
            content = @Content(schema = @Schema(implementation = PedidoResponse.class)))
    @APIResponse(responseCode = "404", description = "Pagamento inexistente ou de outro cliente (e, fora de dev e test, "
            + "a própria rota).")
    @APIResponse(responseCode = "409", description = "O pagamento não é um PIX pendente, ou foi alterado por outra operação.")
    public PedidoResponse simularConfirmacao(@PathParam("codigo") UUID codigo, @Context SecurityContext seguranca) {
        return service.simularConfirmacaoPix(UUID.fromString(jwt.getSubject()), seguranca.isUserInRole("ADMIN"), codigo);
    }
}
