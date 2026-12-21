package br.com.juliherms.pedido.api;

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
public class PagamentoSimulacaoResource {

    private final PedidoService service;
    private final JsonWebToken jwt;

    public PagamentoSimulacaoResource(PedidoService service, JsonWebToken jwt) {
        this.service = service;
        this.jwt = jwt;
    }

    @POST
    @Path("/{codigo}/simular-confirmacao")
    public PedidoResponse simularConfirmacao(@PathParam("codigo") UUID codigo, @Context SecurityContext seguranca) {
        return service.simularConfirmacaoPix(UUID.fromString(jwt.getSubject()), seguranca.isUserInRole("ADMIN"), codigo);
    }
}
