package br.com.juliherms.shared;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class CpfValidator implements ConstraintValidator<Cpf, String> {

    @Override
    public boolean isValid(String valor, ConstraintValidatorContext contexto) {
        // Nulo/vazio fica por conta de @NotBlank, para não duplicar erros.
        return valor == null || valor.isBlank() || Documentos.cpfValido(valor);
    }
}
