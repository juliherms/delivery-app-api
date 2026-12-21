package br.com.juliherms.entrega.api;

import br.com.juliherms.pagamento.domain.Pagamento;
import br.com.juliherms.pagamento.domain.FormaPagamento;
import br.com.juliherms.pedido.domain.Pedido;
import br.com.juliherms.pedido.domain.StatusPedido;
import br.com.juliherms.pedido.api.StatusPedidoResponse;
import br.com.juliherms.shared.EnderecoResponse;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Detalhe da entrega para o entregador atribuído: endereço completo, nome e telefone do cliente (nunca CPF nem email) e
 * o troco. O histórico só vem no detalhe; nas listagens fica ausente (evita uma consulta por pedido).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record EntregaResponse(UUID codigo, StatusPedido status, Restaurante restaurante, EnderecoResponse enderecoEntrega,
        Cliente cliente, FormaPagamento formaPagamento, BigDecimal total, BigDecimal trocoPara, OffsetDateTime reservadoEm,
        List<StatusPedidoResponse.Historico> historico) {

    public record Restaurante(String nome, EnderecoResponse endereco) {
    }

    public record Cliente(String nome, String telefone) {
    }

    public static EntregaResponse de(Pedido p, Pagamento pagamento, boolean comHistorico) {
        return new EntregaResponse(p.getCodigo(), p.getStatus(),
                new Restaurante(p.getRestaurante().getNome(), EnderecoResponse.de(p.getRestaurante().getEndereco())),
                EnderecoResponse.de(p.getEnderecoEntrega()),
                new Cliente(p.getCliente().getUsuario().getNome(), p.getCliente().getTelefone()),
                p.getFormaPagamento(), p.getTotal(), pagamento == null ? null : pagamento.getTrocoPara(),
                p.getReservadoEm(), comHistorico ? StatusPedidoResponse.de(p).historico() : null);
    }
}
