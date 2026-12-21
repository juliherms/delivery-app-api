package br.com.juliherms.pedido.api;

import br.com.juliherms.pagamento.domain.FormaPagamento;
import br.com.juliherms.shared.EnderecoRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@CartaoCoerente
public record CriarPedidoRequest(
        @NotNull UUID restauranteCodigo,
        @NotNull FormaPagamento formaPagamento,
        @NotNull @Size(min = 1, max = 30, message = "O pedido deve ter de 1 a 30 itens") @SemProdutosRepetidos
        List<@NotNull @Valid ItemPedidoRequest> itens,
        @Valid EnderecoRequest enderecoEntrega,
        @DecimalMin("0.01") @Digits(integer = 8, fraction = 2) BigDecimal trocoPara,
        @Valid CartaoRequest cartao) {
}
