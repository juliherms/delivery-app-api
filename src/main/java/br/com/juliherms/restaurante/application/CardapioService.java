package br.com.juliherms.restaurante.application;

import br.com.juliherms.restaurante.api.CardapioResponse;
import br.com.juliherms.restaurante.api.CategoriaRequest;
import br.com.juliherms.restaurante.api.ProdutoRequest;
import br.com.juliherms.restaurante.api.RestauranteResumoResponse;
import br.com.juliherms.restaurante.domain.Categoria;
import br.com.juliherms.restaurante.domain.Produto;
import br.com.juliherms.restaurante.infra.CategoriaRepository;
import br.com.juliherms.restaurante.infra.ProdutoRepository;
import br.com.juliherms.restaurante.infra.RestauranteRepository;
import br.com.juliherms.shared.NegocioException;
import br.com.juliherms.shared.Pagina;
import br.com.juliherms.shared.StatusAprovacao;
import br.com.juliherms.shared.Violacoes;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.PersistenceException;
import jakarta.transaction.Transactional;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

/** Categorias e produtos do dono e cardápio público. Recursos de outro restaurante "não existem" (404). */
@ApplicationScoped
public class CardapioService {

    private final RestauranteService restaurantes;
    private final RestauranteRepository restauranteRepository;
    private final CategoriaRepository categorias;
    private final ProdutoRepository produtos;

    public CardapioService(RestauranteService restaurantes, RestauranteRepository restauranteRepository,
            CategoriaRepository categorias, ProdutoRepository produtos) {
        this.restaurantes = restaurantes;
        this.restauranteRepository = restauranteRepository;
        this.categorias = categorias;
        this.produtos = produtos;
    }

    // ---------- categorias (dono)

    @Transactional
    public Categoria criarCategoria(UUID dono, CategoriaRequest request) {
        var restaurante = restaurantes.buscarDoDono(dono);
        String nome = request.nome().trim();
        if (categorias.existeNome(restaurante.getId(), nome, -1)) {
            throw NegocioException.conflito("Já existe uma categoria com esse nome.");
        }
        var categoria = new Categoria(restaurante, nome, request.ordemExibicao());
        persistir(() -> categorias.persistAndFlush(categoria), "Já existe uma categoria com esse nome.");
        return categoria;
    }

    @Transactional
    public List<Categoria> listarCategorias(UUID dono) {
        return categorias.listarDoRestaurante(restaurantes.buscarDoDono(dono).getId());
    }

    @Transactional
    public Categoria atualizarCategoria(UUID dono, UUID codigo, CategoriaRequest request) {
        var categoria = categoriaDoDono(dono, codigo);
        String nome = request.nome().trim();
        if (categorias.existeNome(categoria.getRestaurante().getId(), nome, categoria.getId())) {
            throw NegocioException.conflito("Já existe uma categoria com esse nome.");
        }
        categoria.atualizar(nome, request.ordemExibicao());
        persistir(categorias::flush, "Já existe uma categoria com esse nome.");
        return categoria;
    }

    @Transactional
    public void apagarCategoria(UUID dono, UUID codigo) {
        var categoria = categoriaDoDono(dono, codigo);
        if (produtos.categoriaTemProdutos(categoria.getId())) {
            throw NegocioException.regraViolada("A categoria tem produtos; apague ou mova os produtos antes.");
        }
        categorias.delete(categoria);
    }

    // ---------- produtos (dono)

    @Transactional
    public Produto criarProduto(UUID dono, ProdutoRequest request) {
        var restaurante = restaurantes.buscarDoDono(dono);
        var categoria = categoriaDoRestaurante(request.categoriaCodigo(), restaurante.getId());
        String nome = request.nome().trim();
        if (produtos.existeNomeNaCategoria(categoria.getId(), nome, -1)) {
            throw NegocioException.conflito("Já existe um produto com esse nome na categoria.");
        }
        boolean disponivel = request.disponivel() == null || request.disponivel();
        var produto = new Produto(categoria, nome, descricao(request), request.preco(), disponivel);
        persistir(() -> produtos.persistAndFlush(produto), "Já existe um produto com esse nome na categoria.");
        return produto;
    }

    @Transactional
    public Pagina<Produto> listarProdutos(UUID dono, UUID categoria, int pagina, int tamanho) {
        return produtos.listarDoRestaurante(restaurantes.buscarDoDono(dono).getId(), categoria, pagina, tamanho);
    }

    @Transactional
    public Produto atualizarProduto(UUID dono, UUID codigo, ProdutoRequest request) {
        var restaurante = restaurantes.buscarDoDono(dono);
        var produto = produtos.buscarDoRestaurante(codigo, restaurante.getId())
                .orElseThrow(() -> NegocioException.naoEncontrado("Produto não encontrado."));
        var categoria = categoriaDoRestaurante(request.categoriaCodigo(), restaurante.getId());
        String nome = request.nome().trim();
        if (produtos.existeNomeNaCategoria(categoria.getId(), nome, produto.getId())) {
            throw NegocioException.conflito("Já existe um produto com esse nome na categoria.");
        }
        boolean disponivel = request.disponivel() == null ? produto.isDisponivel() : request.disponivel();
        produto.atualizar(categoria, nome, descricao(request), request.preco(), disponivel);
        persistir(produtos::flush, "Já existe um produto com esse nome na categoria.");
        return produto;
    }

    @Transactional
    public void apagarProduto(UUID dono, UUID codigo) {
        var restaurante = restaurantes.buscarDoDono(dono);
        var produto = produtos.buscarDoRestaurante(codigo, restaurante.getId())
                .orElseThrow(() -> NegocioException.naoEncontrado("Produto não encontrado."));
        produtos.delete(produto);
    }

    // ---------- cardápio público

    /** Categorias por ordem (nula por último, empate por nome), só com produtos disponíveis; omite as vazias. */
    @Transactional
    public CardapioResponse cardapio(UUID codigoRestaurante) {
        var restaurante = restauranteRepository.buscarPorCodigo(codigoRestaurante)
                .filter(r -> r.getStatus() == StatusAprovacao.ATIVO)
                .orElseThrow(() -> NegocioException.naoEncontrado("Restaurante não encontrado."));

        var porCategoria = new LinkedHashMap<Long, List<CardapioResponse.ProdutoCardapio>>();
        for (var p : produtos.disponiveisDoRestaurante(restaurante.getId())) {
            porCategoria.computeIfAbsent(p.getCategoria().getId(), k -> new ArrayList<>())
                    .add(new CardapioResponse.ProdutoCardapio(p.getCodigo(), p.getNome(), p.getDescricao(), p.getPreco()));
        }
        var resultado = new ArrayList<CardapioResponse.CategoriaCardapio>();
        for (var c : categorias.listarDoRestaurante(restaurante.getId())) {
            var itens = porCategoria.get(c.getId());
            if (itens != null) {
                resultado.add(new CardapioResponse.CategoriaCardapio(c.getCodigo(), c.getNome(), c.getOrdemExibicao(), itens));
            }
        }
        return new CardapioResponse(RestauranteResumoResponse.de(restaurante), resultado);
    }

    /** Para o módulo de pedido: produtos pelos códigos; código inexistente retorna 404. */
    @Transactional
    public java.util.Map<UUID, Produto> produtosPorCodigo(java.util.Collection<UUID> codigos) {
        var achados = new java.util.HashMap<UUID, Produto>();
        produtos.porCodigos(codigos).forEach(p -> achados.put(p.getCodigo(), p));
        for (UUID codigo : codigos) {
            if (!achados.containsKey(codigo)) {
                throw NegocioException.naoEncontrado("Produto não encontrado: " + codigo + ".");
            }
        }
        return achados;
    }

    // ---------- auxiliares

    private Categoria categoriaDoDono(UUID dono, UUID codigo) {
        return categoriaDoRestaurante(codigo, restaurantes.buscarDoDono(dono).getId());
    }

    private Categoria categoriaDoRestaurante(UUID codigo, Long restauranteId) {
        return categorias.buscarDoRestaurante(codigo, restauranteId)
                .orElseThrow(() -> NegocioException.naoEncontrado("Categoria não encontrada."));
    }

    private static String descricao(ProdutoRequest request) {
        return request.descricao() == null || request.descricao().isBlank() ? null : request.descricao().trim();
    }

    /** Corrida entre dois pedidos iguais: o índice UNIQUE decide; outras falhas seguem como erro real. */
    private static void persistir(Runnable operacao, String mensagemConflito) {
        try {
            operacao.run();
        } catch (PersistenceException e) {
            if (Violacoes.ehUnicidade(e)) {
                throw NegocioException.conflito(mensagemConflito);
            }
            throw e;
        }
    }
}
