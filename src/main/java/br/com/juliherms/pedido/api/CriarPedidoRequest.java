package br.com.juliherms.pedido.api;

import org.eclipse.microprofile.openapi.annotations.media.Schema;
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
        @Schema(examples = "3f2b8c1e-5a4d-4e8b-9c3a-1d2e3f4a5b6c", description = "Código do restaurante (ATIVO e aberto).")
        @NotNull UUID restauranteCodigo,
        @Schema(examples = "PIX") @NotNull FormaPagamento formaPagamento,
        @Schema(description = "De 1 a 30 itens, sem produto repetido.")
        @NotNull @Size(min = 1, max = 30, message = "O pedido deve ter de 1 a 30 itens") @SemProdutosRepetidos
        List<@NotNull @Valid ItemPedidoRequest> itens,
        @Schema(description = "Opcional: sem ele vale o primeiro endereço do cliente.") @Valid EnderecoRequest enderecoEntrega,
        @Schema(examples = "100.00", description = "Só para DINHEIRO; não pode ser menor que o total do pedido.")
        @DecimalMin("0.01") @Digits(integer = 8, fraction = 2) BigDecimal trocoPara,
        @Schema(description = "Obrigatório só para CARTAO_CREDITO; nunca é guardado nem devolvido.") @Valid CartaoRequest cartao) {
}
