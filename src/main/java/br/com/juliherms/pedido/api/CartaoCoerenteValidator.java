package br.com.juliherms.pedido.api;

import br.com.juliherms.pagamento.domain.FormaPagamento;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class CartaoCoerenteValidator implements ConstraintValidator<CartaoCoerente, CriarPedidoRequest> {

    @Override
    public boolean isValid(CriarPedidoRequest r, ConstraintValidatorContext contexto) {
        if (r == null || r.formaPagamento() == null) {
            return true; // @NotNull cuida da ausência
        }
        boolean cartao = r.formaPagamento() == FormaPagamento.CARTAO_CREDITO;
        if (cartao && r.cartao() == null) {
            return violar(contexto, "Dados do cartão são obrigatórios para cartão de crédito");
        }
        if (!cartao && r.cartao() != null) {
            return violar(contexto, "Dados do cartão só valem para cartão de crédito");
        }
        return true;
    }

    private static boolean violar(ConstraintValidatorContext contexto, String mensagem) {
        contexto.disableDefaultConstraintViolation();
        contexto.buildConstraintViolationWithTemplate(mensagem).addPropertyNode("cartao").addConstraintViolation();
        return false;
    }
}
