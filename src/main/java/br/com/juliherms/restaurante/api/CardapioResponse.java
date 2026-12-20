package br.com.juliherms.restaurante.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record CardapioResponse(RestauranteResumoResponse restaurante, List<CategoriaCardapio> categorias) {

    public record CategoriaCardapio(UUID codigo, String nome, Integer ordemExibicao, List<ProdutoCardapio> produtos) {
    }

    public record ProdutoCardapio(UUID codigo, String nome, String descricao, BigDecimal preco) {
    }
}
