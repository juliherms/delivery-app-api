package br.com.juliherms.pedido.api;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import static java.lang.annotation.ElementType.*;

@Documented
@Constraint(validatedBy = SemProdutosRepetidosValidator.class)
@Target({FIELD, PARAMETER, RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface SemProdutosRepetidos {
    String message() default "O mesmo produto não pode aparecer em mais de um item";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};
}
