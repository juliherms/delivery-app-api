package br.com.juliherms.pedido.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Dados do cartão: existem só durante a requisição. Número e CVV nunca são persistidos, logados nem devolvidos.
 * Sem validação de Luhn (simulação aceita qualquer número de teste).
 */
public record CartaoRequest(
        @NotBlank @Pattern(regexp = "\\d{13,19}", message = "Número do cartão deve ter de 13 a 19 dígitos")
        String numero,
        @NotBlank @ValidadeCartao String validade,
        @NotBlank @Pattern(regexp = "\\d{3,4}", message = "CVV deve ter 3 ou 4 dígitos") String cvv,
        @NotBlank @Size(max = 120) String titular) {

    /** Evita vazar número e CVV se alguém imprimir o objeto por engano. */
    @Override
    public String toString() {
        return "CartaoRequest[numero=****, validade=****, cvv=***, titular=****]";
    }
}
