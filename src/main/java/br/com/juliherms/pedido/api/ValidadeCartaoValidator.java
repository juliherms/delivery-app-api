package br.com.juliherms.pedido.api;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.regex.Pattern;

public class ValidadeCartaoValidator implements ConstraintValidator<ValidadeCartao, String> {

    /** Fuso do negócio: a validade vale até o fim do mês no Brasil, não no fuso do servidor. */
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    private static final Pattern FORMATO = Pattern.compile("^(0[1-9]|1[0-2])/(\\d{4})$");

    @Override
    public boolean isValid(String validade, ConstraintValidatorContext contexto) {
        if (validade == null || validade.isBlank()) {
            return true; // @NotBlank cuida da ausência
        }
        var m = FORMATO.matcher(validade);
        if (!m.matches()) {
            return false;
        }
        var vence = YearMonth.of(Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)));
        return !vence.isBefore(YearMonth.now(FUSO));
    }
}
