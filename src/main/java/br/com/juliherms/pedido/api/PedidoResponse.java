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
public record PedidoResponse(UUID codigo, RestauranteRef restaurante, ClienteRef cliente, StatusPedido status,
        FormaPagamento formaPagamento, List<ItemResponse> itens, EnderecoResponse enderecoEntrega,
        BigDecimal subtotal, BigDecimal taxaEntrega, BigDecimal total, PagamentoResponse pagamento,
        OffsetDateTime criadoEm) {

    public record RestauranteRef(UUID codigo, String nome) {
    }

    public record ClienteRef(String nome, String telefone) {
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
                cliente, p.getStatus(), p.getFormaPagamento(),
                p.getItens().stream().map(PedidoResponse::item).toList(),
                EnderecoResponse.de(p.getEnderecoEntrega()), p.getSubtotal(), p.getTaxaEntrega(), p.getTotal(),
                pagamento == null ? null : new PagamentoResponse(pagamento.getCodigo(), pagamento.getForma(),
                        pagamento.getStatus(), pagamento.getValor(), pagamento.getTrocoPara(), pagamento.getCodigoPix(),
                        pagamento.getExpiraEm(), pagamento.getUltimos4Digitos(), pagamento.getBandeira()),
                p.getCriadoEm());
    }

    private static ItemResponse item(ItemPedido i) {
        return new ItemResponse(i.getNomeProduto(), i.getPrecoUnitario(), i.getQuantidade(), i.getObservacao(),
                i.getSubtotal());
    }
}
