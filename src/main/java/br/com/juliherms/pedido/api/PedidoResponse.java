package br.com.juliherms.pedido.api;

import br.com.juliherms.pagamento.domain.Bandeira;
import br.com.juliherms.pagamento.domain.FormaPagamento;
import br.com.juliherms.pagamento.domain.Pagamento;
import br.com.juliherms.pagamento.domain.StatusPagamento;
import br.com.juliherms.pedido.domain.ItemPedido;
import br.com.juliherms.pedido.domain.Pedido;
import br.com.juliherms.pedido.domain.StatusPedido;
import br.com.juliherms.shared.EnderecoResponse;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Detalhe do pedido. {@code cliente} só aparece para o restaurante (nome e telefone, nunca CPF nem email). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PedidoResponse(UUID codigo, RestauranteRef restaurante, ClienteRef cliente, EntregadorRef entregador,
        StatusPedido status,
        FormaPagamento formaPagamento, List<ItemResponse> itens, EnderecoResponse enderecoEntrega,
        BigDecimal subtotal, BigDecimal taxaEntrega, BigDecimal total, PagamentoResponse pagamento,
        OffsetDateTime criadoEm) {

    public record RestauranteRef(UUID codigo, String nome) {
    }

    public record ClienteRef(String nome, String telefone) {
    }

    /** Quem está entregando: só nome e veículo (nunca CPF, email nem telefone). Some se o pedido perde o entregador. */
    public record EntregadorRef(String nome, String veiculo) {

        public static EntregadorRef de(Pedido p) {
            var e = p.getEntregador();
            return e == null ? null : new EntregadorRef(e.getUsuario().getNome(), e.getVeiculo());
        }
    }

    public record ItemResponse(String nomeProduto, BigDecimal precoUnitario, int quantidade, String observacao,
            BigDecimal subtotal) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PagamentoResponse(UUID codigo, FormaPagamento forma, StatusPagamento status, BigDecimal valor,
            BigDecimal trocoPara, String codigoPix, OffsetDateTime expiraEm, String ultimos4Digitos,
            Bandeira bandeira) {
    }

    public static PedidoResponse de(Pedido p, Pagamento pagamento, boolean incluirCliente) {
        var cliente = incluirCliente
                ? new ClienteRef(p.getCliente().getUsuario().getNome(), p.getCliente().getTelefone())
                : null;
        return new PedidoResponse(p.getCodigo(),
                new RestauranteRef(p.getRestaurante().getCodigo(), p.getRestaurante().getNome()),
                cliente, EntregadorRef.de(p), p.getStatus(), p.getFormaPagamento(),
                p.getItens().stream().map(PedidoResponse::item).toList(),
                EnderecoResponse.de(p.getEnderecoEntrega()), p.getSubtotal(), p.getTaxaEntrega(), p.getTotal(),
                pagamento == null ? null : pagamento(pagamento, incluirCliente),
                p.getCriadoEm());
    }

    /**
     * Visão do cliente: tudo. Visão do restaurante e do Admin: só forma, status, valor e troco; o código PIX, o código do
     * pagamento e os dados do cartão (4 últimos dígitos e bandeira) são do cliente e não ajudam a preparar o pedido.
     */
    private static PagamentoResponse pagamento(Pagamento pg, boolean visaoDoRestaurante) {
        if (visaoDoRestaurante) {
            return new PagamentoResponse(null, pg.getForma(), pg.getStatus(), pg.getValor(), pg.getTrocoPara(), null, null,
                    null, null);
        }
        return new PagamentoResponse(pg.getCodigo(), pg.getForma(), pg.getStatus(), pg.getValor(), pg.getTrocoPara(),
                pg.getCodigoPix(), pg.getExpiraEm(), pg.getUltimos4Digitos(), pg.getBandeira());
    }

    private static ItemResponse item(ItemPedido i) {
        return new ItemResponse(i.getNomeProduto(), i.getPrecoUnitario(), i.getQuantidade(), i.getObservacao(),
                i.getSubtotal());
    }
}
