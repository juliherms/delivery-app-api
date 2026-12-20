package br.com.juliherms.pedido.api;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.PARAMETER;
import static java.lang.annotation.ElementType.RECORD_COMPONENT;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Validade no formato MM/AAAA e ainda não vencida (o mês corrente ainda vale). */
@Documented
@Constraint(validatedBy = ValidadeCartaoValidator.class)
@Target({FIELD, PARAMETER, RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidadeCartao {
    String message() default "Validade deve estar no formato MM/AAAA e não pode estar vencida";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};
}
