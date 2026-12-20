package br.com.juliherms.restaurante.infra;

import br.com.juliherms.restaurante.domain.Categoria;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class CategoriaRepository implements PanacheRepository<Categoria> {

    private static final String ORDEM = " order by ordemExibicao asc nulls last, lower(nome)";

    public List<Categoria> listarDoRestaurante(Long restauranteId) {
        return list("restaurante.id = ?1" + ORDEM, restauranteId);
    }

    /** Só encontra categorias do restaurante informado: de outro dono, a categoria "não existe". */
    public Optional<Categoria> buscarDoRestaurante(UUID codigo, Long restauranteId) {
        return find("codigo = ?1 and restaurante.id = ?2", codigo, restauranteId).firstResultOptional();
    }

    /** exceto = id da própria categoria numa atualização; -1 quando não há. */
    public boolean existeNome(Long restauranteId, String nome, long exceto) {
        return count("restaurante.id = ?1 and lower(nome) = lower(?2) and id <> ?3", restauranteId, nome, exceto) > 0;
    }
}
