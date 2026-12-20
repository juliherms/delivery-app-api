package br.com.juliherms.restaurante.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CategoriaRequest(@NotBlank @Size(max = 100) String nome, @Min(0) Integer ordemExibicao) {
}
