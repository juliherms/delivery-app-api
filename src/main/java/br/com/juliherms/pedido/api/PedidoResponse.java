package br.com.juliherms.pedido.api;

import org.eclipse.microprofile.openapi.annotations.media.Schema;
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
public record PedidoResponse(
        @Schema(examples = "9c8b7a65-4d3e-4f21-a0b9-8c7d6e5f4a3b") UUID codigo,
        RestauranteRef restaurante,
        @Schema(description = "Só na visão do restaurante: nome e telefone, nunca CPF nem e-mail.") ClienteRef cliente,
        @Schema(description = "A partir de ENTREGADOR_ATRIBUIDO: só nome e veículo.") EntregadorRef entregador,
        @Schema(examples = "CONFIRMADO") StatusPedido status,
        @Schema(examples = "PIX") FormaPagamento formaPagamento,
        List<ItemResponse> itens, EnderecoResponse enderecoEntrega,
        @Schema(examples = "85.80", description = "Soma dos itens.") BigDecimal subtotal,
        @Schema(examples = "7.50") BigDecimal taxaEntrega,
        @Schema(examples = "93.30", description = "subtotal + taxaEntrega.") BigDecimal total,
        PagamentoResponse pagamento,
        @Schema(examples = "2026-12-22T12:30:00-03:00") OffsetDateTime criadoEm) {

    public record RestauranteRef(@Schema(examples = "3f2b8c1e-5a4d-4e8b-9c3a-1d2e3f4a5b6c") UUID codigo,
            @Schema(examples = "Pizzaria Bella Massa") String nome) {
    }

    public record ClienteRef(@Schema(examples = "Maria da Silva") String nome,
            @Schema(examples = "(11) 90000-0000") String telefone) {
    }

    /** Quem está entregando: só nome e veículo (nunca CPF, email nem telefone). Some se o pedido perde o entregador. */
    public record EntregadorRef(@Schema(examples = "Carlos Souza") String nome,
            @Schema(examples = "Moto Honda CG 160") String veiculo) {

        public static EntregadorRef de(Pedido p) {
            var e = p.getEntregador();
            return e == null ? null : new EntregadorRef(e.getUsuario().getNome(), e.getVeiculo());
        }
    }

    public record ItemResponse(
            @Schema(examples = "Pizza Margherita", description = "Cópia do nome no momento do pedido.") String nomeProduto,
            @Schema(examples = "42.90", description = "Cópia do preço no momento do pedido.") BigDecimal precoUnitario,
            @Schema(examples = "2") int quantidade, @Schema(examples = "Sem cebola") String observacao,
            @Schema(examples = "85.80") BigDecimal subtotal) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PagamentoResponse(
            @Schema(examples = "1d2c3b4a-5f6e-4a7b-8c9d-0e1f2a3b4c5d", description = "Usado na confirmação simulada do PIX.")
            UUID codigo,
            @Schema(examples = "PIX") FormaPagamento forma,
            @Schema(examples = "PENDENTE") StatusPagamento status,
            @Schema(examples = "93.30") BigDecimal valor,
            @Schema(examples = "100.00", description = "Só em dinheiro.") BigDecimal trocoPara,
            @Schema(examples = "00020126EXEMPLOPIXSIMULADO6304ABCD", description = "Código copia-e-cola (simulado); só em PIX.")
            String codigoPix,
            @Schema(examples = "2026-12-22T12:45:00-03:00", description = "Só em PIX: expira em 15 minutos.")
            OffsetDateTime expiraEm,
            @Schema(examples = "1111", description = "Só em cartão: nunca o número completo nem o CVV.") String ultimos4Digitos,
            @Schema(examples = "VISA", description = "Só em cartão.") Bandeira bandeira) {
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
