package br.com.juliherms.restaurante.infra;

import br.com.juliherms.restaurante.domain.Restaurante;
import br.com.juliherms.shared.Pagina;
import br.com.juliherms.shared.StatusAprovacao;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import io.quarkus.panache.common.Page;
import jakarta.enterprise.context.ApplicationScoped;
import java.text.Normalizer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class RestauranteRepository implements PanacheRepository<Restaurante> {

    public boolean existePorCnpj(String cnpj) {
        return count("cnpj", cnpj) > 0;
    }

    public Optional<Restaurante> buscarPorDono(UUID codigoUsuario) {
        return find("usuario.codigo", codigoUsuario).firstResultOptional();
    }

    public Optional<Restaurante> buscarPorCodigo(UUID codigo) {
        return find("codigo", codigo).firstResultOptional();
    }

    public Pagina<Restaurante> listarPorStatus(StatusAprovacao status, int pagina, int tamanho) {
        var q = status == null
                ? find("order by lower(nome)")
                : find("status = ?1 order by lower(nome)", status);
        return new Pagina<>(q.page(Page.of(pagina, tamanho)).list(), pagina, tamanho, q.count());
    }

    /** Restaurantes ATIVO (abertos ou fechados); nome e cidade por "contém", sem caixa nem acento. */
    public Pagina<Restaurante> pesquisarAtivos(String nome, String cidade, int pagina, int tamanho) {
        var sb = new StringBuilder("status = :status");
        var params = new HashMap<String, Object>();
        params.put("status", StatusAprovacao.ATIVO);
        if (nome != null && !nome.isBlank()) {
            sb.append(" and lower(function('unaccent', nome)) like :nome escape '\\'");
            params.put("nome", contem(nome));
        }
        if (cidade != null && !cidade.isBlank()) {
            sb.append(" and lower(function('unaccent', endereco.cidade)) like :cidade escape '\\'");
            params.put("cidade", contem(cidade));
        }
        var q = find(sb + " order by lower(nome)", params);
        return new Pagina<>(q.page(Page.of(pagina, tamanho)).list(), pagina, tamanho, q.count());
    }

    /** Remove acentos, ignora caixa e escapa os curingas do LIKE. */
    static String contem(String termo) {
        String semAcento = Normalizer.normalize(termo.trim(), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        String escapado = semAcento.toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escapado + "%";
    }
}
