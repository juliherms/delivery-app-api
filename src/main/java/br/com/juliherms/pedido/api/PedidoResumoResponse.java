package br.com.juliherms.pedido.api;

import br.com.juliherms.pagamento.domain.FormaPagamento;
import br.com.juliherms.pedido.domain.Pedido;
import br.com.juliherms.pedido.domain.StatusPedido;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PedidoResumoResponse(UUID codigo, PedidoResponse.RestauranteRef restaurante, String clienteNome,
        StatusPedido status, BigDecimal total, FormaPagamento formaPagamento, OffsetDateTime criadoEm) {

    public static PedidoResumoResponse de(Pedido p, boolean incluirCliente) {
        return new PedidoResumoResponse(p.getCodigo(),
                new PedidoResponse.RestauranteRef(p.getRestaurante().getCodigo(), p.getRestaurante().getNome()),
                incluirCliente ? p.getCliente().getUsuario().getNome() : null,
                p.getStatus(), p.getTotal(), p.getFormaPagamento(), p.getCriadoEm());
    }
}
