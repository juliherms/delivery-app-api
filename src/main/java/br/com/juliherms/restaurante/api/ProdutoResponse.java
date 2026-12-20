package br.com.juliherms.restaurante.api;

import br.com.juliherms.restaurante.domain.Produto;
import java.math.BigDecimal;
import java.util.UUID;

public record ProdutoResponse(UUID codigo, String nome, String descricao, BigDecimal preco, boolean disponivel,
        UUID categoriaCodigo) {

    public static ProdutoResponse de(Produto p) {
        return new ProdutoResponse(p.getCodigo(), p.getNome(), p.getDescricao(), p.getPreco(), p.isDisponivel(),
                p.getCategoria().getCodigo());
    }
}
