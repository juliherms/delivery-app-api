package br.com.juliherms.pedido.api;

import static java.lang.annotation.ElementType.TYPE;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Dados do cartão são obrigatórios com CARTAO_CREDITO e proibidos com as outras formas. */
@Documented
@Constraint(validatedBy = CartaoCoerenteValidator.class)
@Target(TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface CartaoCoerente {
    String message() default "Dados do cartão inconsistentes com a forma de pagamento";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};
}
