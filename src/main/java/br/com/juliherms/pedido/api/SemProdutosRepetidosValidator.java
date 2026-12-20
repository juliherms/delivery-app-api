package br.com.juliherms.pedido.api;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

public class SemProdutosRepetidosValidator implements ConstraintValidator<SemProdutosRepetidos, List<ItemPedidoRequest>> {

    @Override
    public boolean isValid(List<ItemPedidoRequest> itens, ConstraintValidatorContext contexto) {
        if (itens == null) {
            return true;
        }
        var vistos = new HashSet<UUID>();
        for (var item : itens) {
            if (item != null && item.produtoCodigo() != null && !vistos.add(item.produtoCodigo())) {
                return false;
            }
        }
        return true;
    }
}
