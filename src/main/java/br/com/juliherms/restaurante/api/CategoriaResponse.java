package br.com.juliherms.restaurante.api;

import br.com.juliherms.restaurante.domain.Categoria;
import java.util.UUID;

public record CategoriaResponse(UUID codigo, String nome, Integer ordemExibicao) {

    public static CategoriaResponse de(Categoria c) {
        return new CategoriaResponse(c.getCodigo(), c.getNome(), c.getOrdemExibicao());
    }
}
