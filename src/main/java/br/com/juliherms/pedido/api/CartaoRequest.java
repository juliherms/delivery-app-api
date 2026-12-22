package br.com.juliherms.pedido.api;

import org.eclipse.microprofile.openapi.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Dados do cartão: existem só durante a requisição. Número e CVV nunca são persistidos, logados nem devolvidos.
 * Sem validação de Luhn (simulação aceita qualquer número de teste).
 */
public record CartaoRequest(
        @Schema(examples = "4111111111111111", description = "De 13 a 19 dígitos, sem validação de Luhn. Na simulação, "
                + "o número terminado em 0000 é recusado.")
        @NotBlank @Pattern(regexp = "\\d{13,19}", message = "Número do cartão deve ter de 13 a 19 dígitos")
        String numero,
        @Schema(examples = "12/2030", description = "MM/AAAA, ainda não vencida.") @NotBlank @ValidadeCartao String validade,
        @Schema(examples = "123") @NotBlank @Pattern(regexp = "\\d{3,4}", message = "CVV deve ter 3 ou 4 dígitos") String cvv,
        @Schema(examples = "MARIA DA SILVA") @NotBlank @Size(max = 120) String titular) {

    /** Evita vazar número e CVV se alguém imprimir o objeto por engano. */
    @Override
    public String toString() {
        return "CartaoRequest[numero=****, validade=****, cvv=***, titular=****]";
    }
}
