package br.com.juliherms.restaurante.infra;

import br.com.juliherms.restaurante.domain.Produto;
import br.com.juliherms.shared.Pagina;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import io.quarkus.panache.common.Page;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class ProdutoRepository implements PanacheRepository<Produto> {

    public Optional<Produto> buscarDoRestaurante(UUID codigo, Long restauranteId) {
        return find("codigo = ?1 and categoria.restaurante.id = ?2", codigo, restauranteId).firstResultOptional();
    }

    public List<Produto> porCodigos(java.util.Collection<UUID> codigos) {
        return list("codigo in ?1", codigos);
    }

    public boolean categoriaTemProdutos(Long categoriaId) {
        return count("categoria.id", categoriaId) > 0;
    }

    /** exceto = id do próprio produto numa atualização; -1 quando não há. */
    public boolean existeNomeNaCategoria(Long categoriaId, String nome, long exceto) {
        return count("categoria.id = ?1 and lower(nome) = lower(?2) and id <> ?3", categoriaId, nome, exceto) > 0;
    }

    public Pagina<Produto> listarDoRestaurante(Long restauranteId, UUID categoria, int pagina, int tamanho) {
        String consulta = "categoria.restaurante.id = ?1" + (categoria != null ? " and categoria.codigo = ?2" : "");
        var q = categoria != null
                ? find(consulta + " order by lower(categoria.nome), lower(nome)", restauranteId, categoria)
                : find(consulta + " order by lower(categoria.nome), lower(nome)", restauranteId);
        long total = q.count();
        List<Produto> itens = q.page(Page.of(pagina, tamanho)).list();
        return new Pagina<>(itens, pagina, tamanho, total);
    }

    /** Produtos disponíveis do restaurante, para o cardápio público. */
    public List<Produto> disponiveisDoRestaurante(Long restauranteId) {
        return list("categoria.restaurante.id = ?1 and disponivel = true order by lower(nome)", restauranteId);
    }
}
