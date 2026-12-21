package br.com.juliherms.entrega.api;

import br.com.juliherms.pagamento.domain.FormaPagamento;
import br.com.juliherms.pedido.domain.Pedido;
import br.com.juliherms.shared.EnderecoResponse;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Resumo para o entregador escolher: restaurante (nome e endereço), só bairro e cidade da entrega, taxa e forma de
 * pagamento. Nunca nome, telefone nem endereço completo do cliente, nem o troco: isso só aparece depois do aceite.
 */
public record EntregaDisponivelResponse(UUID codigo, Restaurante restaurante, String entregaBairro, String entregaCidade,
        BigDecimal taxaEntrega, FormaPagamento formaPagamento, OffsetDateTime criadoEm) {

    public record Restaurante(String nome, EnderecoResponse endereco) {
    }

    public static EntregaDisponivelResponse de(Pedido p) {
        return new EntregaDisponivelResponse(p.getCodigo(),
                new Restaurante(p.getRestaurante().getNome(), EnderecoResponse.de(p.getRestaurante().getEndereco())),
                p.getEnderecoEntrega().getBairro(), p.getEnderecoEntrega().getCidade(), p.getTaxaEntrega(),
                p.getFormaPagamento(), p.getCriadoEm());
    }
}
