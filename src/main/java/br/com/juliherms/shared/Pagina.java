package br.com.juliherms.shared;

import java.util.List;

/** Resposta padrão de listagens paginadas: { content, page, size, totalElements }. */
public record Pagina<T>(List<T> content, int page, int size, long totalElements) {

    public static final int TAMANHO_PADRAO = 20;
    public static final int TAMANHO_MAXIMO = 100;

    public <R> Pagina<R> mapear(java.util.function.Function<T, R> f) {
        return new Pagina<>(content.stream().map(f).toList(), page, size, totalElements);
    }
}
