package br.com.juliherms.pedido.application;

import br.com.juliherms.auth.application.UsuarioService;
import br.com.juliherms.cliente.application.ClienteService;
import br.com.juliherms.pagamento.application.PagamentoService;
import br.com.juliherms.pagamento.domain.Bandeira;
import br.com.juliherms.pagamento.domain.FormaPagamento;
import br.com.juliherms.pagamento.domain.Pagamento;
import br.com.juliherms.pagamento.domain.PagamentoAprovado;
import br.com.juliherms.pagamento.domain.PagamentoExpirado;
import br.com.juliherms.pagamento.domain.PagamentoRecusado;
import br.com.juliherms.pedido.api.CriarPedidoRequest;
import br.com.juliherms.pedido.api.PedidoResponse;
import br.com.juliherms.pedido.api.PedidoResumoResponse;
import br.com.juliherms.pedido.api.StatusPedidoResponse;
import br.com.juliherms.pedido.domain.Ator;
import br.com.juliherms.pedido.domain.ItemPedido;
import br.com.juliherms.pedido.domain.Pedido;
import br.com.juliherms.pedido.domain.StatusPedido;
import br.com.juliherms.pedido.infra.PedidoRepository;
import br.com.juliherms.restaurante.application.CardapioService;
import br.com.juliherms.restaurante.application.RestauranteService;
import br.com.juliherms.shared.Endereco;
import br.com.juliherms.shared.NegocioException;
import br.com.juliherms.shared.Pagina;
import br.com.juliherms.shared.StatusAprovacao;
import br.com.juliherms.shared.Violacoes;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.persistence.PersistenceException;
import jakarta.transaction.Transactional;
import java.util.ArrayList;
import java.util.UUID;
import org.jboss.logging.Logger;

/**
 * Casos de uso de pedido. As respostas são montadas dentro da transação (coleções são lazy).
 * Pedido de outro cliente ou restaurante "não existe" (404).
 */
@ApplicationScoped
public class PedidoService {

    private static final Logger LOG = Logger.getLogger(PedidoService.class);

    private final PedidoRepository repository;
    private final ClienteService clientes;
    private final RestauranteService restaurantes;
    private final CardapioService cardapio;
    private final PagamentoService pagamentos;
    private final UsuarioService usuarios;

    public PedidoService(PedidoRepository repository, ClienteService clientes, RestauranteService restaurantes,
            CardapioService cardapio, PagamentoService pagamentos, UsuarioService usuarios) {
        this.repository = repository;
        this.clientes = clientes;
        this.restaurantes = restaurantes;
        this.cardapio = cardapio;
        this.pagamentos = pagamentos;
        this.usuarios = usuarios;
    }

    // ---------- cliente

    /** Ordem das validações: recursos inexistentes (404) antes das regras de negócio (422). Atômico. */
    @Transactional
    public PedidoResponse criar(UUID usuario, CriarPedidoRequest request) {
        var cliente = clientes.buscarPorUsuario(usuario);
        var restaurante = restaurantes.buscarPorCodigo(request.restauranteCodigo());
        if (restaurante.getStatus() != StatusAprovacao.ATIVO) {
            throw NegocioException.naoEncontrado("Restaurante não encontrado.");
        }
        var codigos = request.itens().stream().map(i -> i.produtoCodigo()).toList();
        var produtos = cardapio.produtosPorCodigo(codigos);

        var forma = request.formaPagamento();
        if (forma != FormaPagamento.DINHEIRO && request.trocoPara() != null) {
            throw NegocioException.regraViolada("O troco só vale para pagamento em dinheiro.");
        }
        if (!restaurante.isAberto()) {
            throw NegocioException.regraViolada("O restaurante está fechado.");
        }
        var itens = new ArrayList<ItemPedido>();
        for (var linha : request.itens()) {
            var produto = produtos.get(linha.produtoCodigo());
            if (!produto.getCategoria().getRestaurante().getId().equals(restaurante.getId())) {
                throw NegocioException.regraViolada("O produto " + produto.getCodigo() + " não pertence ao restaurante.");
            }
            if (!produto.isDisponivel()) {
                throw NegocioException.regraViolada("O produto " + produto.getCodigo() + " está indisponível.");
            }
            itens.add(ItemPedido.de(produto, linha.quantidade(), linha.observacao()));
        }

        Endereco entrega = request.enderecoEntrega() != null
                ? request.enderecoEntrega().paraEntidade()
                : copiaDe(cliente.getEnderecos().get(0));
        var pedido = Pedido.criar(cliente, restaurante, entrega, forma, itens);
        if (forma == FormaPagamento.DINHEIRO) {
            Pagamento.validarTroco(pedido.getTotal(), request.trocoPara());
        }
        repository.persistAndFlush(pedido);
        // PIX e cartão disparam eventos que confirmam ou cancelam o pedido (ver os métodos @Observes abaixo)
        var pagamento = switch (forma) {
            case DINHEIRO -> pagamentos.criarDinheiro(pedido.getId(), pedido.getTotal(), request.trocoPara());
            case PIX -> pagamentos.criarPix(pedido.getId(), pedido.getTotal());
            case CARTAO_CREDITO -> {
                // só os 4 últimos dígitos e a bandeira seguem adiante; número e CVV ficam aqui
                String numero = request.cartao().numero();
                yield pagamentos.criarCartao(pedido.getId(), pedido.getTotal(),
                        numero.substring(numero.length() - 4), Bandeira.de(numero));
            }
        };
        LOG.infof("Pedido criado codigo=%s restaurante=%s forma=%s status=%s total=%s", pedido.getCodigo(),
                restaurante.getCodigo(), forma, pedido.getStatus(), pedido.getTotal());
        return PedidoResponse.de(pedido, pagamento, false);
    }

    @Transactional
    public Pagina<PedidoResumoResponse> listarDoCliente(UUID usuario, StatusPedido status, int pagina, int tamanho) {
        var cliente = clientes.buscarPorUsuario(usuario);
        return repository.listar(cliente.getId(), null, status, pagina, tamanho).mapear(p -> PedidoResumoResponse.de(p, false));
    }

    @Transactional
    public PedidoResponse detalheDoCliente(UUID usuario, UUID codigo) {
        return resposta(pedidoDoCliente(usuario, codigo), false);
    }

    @Transactional
    public StatusPedidoResponse statusDoCliente(UUID usuario, UUID codigo) {
        return StatusPedidoResponse.de(pedidoDoCliente(usuario, codigo));
    }

    @Transactional
    public PedidoResponse cancelarComoCliente(UUID usuario, UUID codigo, String motivo) {
        var cliente = clientes.buscarPorUsuario(usuario);
        var pedido = repository.buscarDoCliente(codigo, cliente.getId()).orElseThrow(PedidoService::naoEncontrado);
        return transitar(pedido, StatusPedido.CANCELADO, Ator.CLIENTE, cliente.getUsuario().getId(), motivo, false);
    }

    // ---------- restaurante

    @Transactional
    public Pagina<PedidoResumoResponse> listarDoRestaurante(UUID dono, StatusPedido status, int pagina, int tamanho) {
        var restaurante = restaurantes.buscarDoDono(dono);
        return repository.listar(null, restaurante.getId(), status, pagina, tamanho).mapear(p -> PedidoResumoResponse.de(p, true));
    }

    @Transactional
    public PedidoResponse detalheDoRestaurante(UUID dono, UUID codigo) {
        return resposta(pedidoDoRestaurante(dono, codigo), true);
    }

    @Transactional
    public PedidoResponse aceitar(UUID dono, UUID codigo) {
        return transitarComoRestaurante(dono, codigo, StatusPedido.EM_PREPARO, null);
    }

    @Transactional
    public PedidoResponse marcarPronto(UUID dono, UUID codigo) {
        return transitarComoRestaurante(dono, codigo, StatusPedido.PRONTO_PARA_RETIRADA, null);
    }

    @Transactional
    public PedidoResponse recusar(UUID dono, UUID codigo, String motivo) {
        return transitarComoRestaurante(dono, codigo, StatusPedido.CANCELADO, motivo);
    }

    // ---------- admin

    @Transactional
    public Pagina<PedidoResumoResponse> listarParaAdmin(StatusPedido status, int pagina, int tamanho) {
        return repository.listar(null, null, status, pagina, tamanho).mapear(p -> PedidoResumoResponse.de(p, true));
    }

    @Transactional
    public PedidoResponse cancelarComoAdmin(UUID admin, UUID codigo, String motivo) {
        var pedido = repository.buscarPorCodigo(codigo).orElseThrow(PedidoService::naoEncontrado);
        Long usuarioId = usuarios.buscarPorCodigo(admin).getId();
        return transitar(pedido, StatusPedido.CANCELADO, Ator.ADMIN, usuarioId, motivo, true);
    }

    // ---------- pagamento (eventos e simulação)

    /** Pagamento aprovado confirma o pedido (ator Sistema). Roda na transação de quem disparou o evento. */
    void aoPagamentoAprovado(@Observes PagamentoAprovado evento) {
        transitarPeloSistema(evento.pedidoId(), StatusPedido.CONFIRMADO, null);
    }

    void aoPagamentoRecusado(@Observes PagamentoRecusado evento) {
        transitarPeloSistema(evento.pedidoId(), StatusPedido.CANCELADO, "pagamento recusado");
    }

    void aoPagamentoExpirado(@Observes PagamentoExpirado evento) {
        transitarPeloSistema(evento.pedidoId(), StatusPedido.CANCELADO, "pagamento expirado");
    }

    private void transitarPeloSistema(Long pedidoId, StatusPedido novo, String motivo) {
        var pedido = repository.findById(pedidoId);
        if (pedido == null) {
            throw new IllegalStateException("Pagamento sem pedido: " + pedidoId);
        }
        pedido.avancarPara(novo, Ator.SISTEMA, null, motivo);
        LOG.infof("Pedido %s agora está %s (sistema)", pedido.getCodigo(), novo);
    }

    /** Só dev e test (a rota é removida dos demais perfis). Cliente dono ou Admin aprovam o PIX na hora. */
    @Transactional
    public PedidoResponse simularConfirmacaoPix(UUID usuario, boolean admin, UUID codigoPagamento) {
        var pagamento = pagamentos.buscarPorCodigo(codigoPagamento)
                .orElseThrow(() -> NegocioException.naoEncontrado("Pagamento não encontrado."));
        var pedido = repository.findById(pagamento.getPedidoId());
        if (!admin) {
            var cliente = clientes.buscarPorUsuario(usuario);
            if (!pedido.getCliente().getId().equals(cliente.getId())) {
                throw NegocioException.naoEncontrado("Pagamento não encontrado.");
            }
        }
        pagamentos.aprovarPix(codigoPagamento);
        return resposta(pedido, admin);
    }

    // ---------- auxiliares

    private PedidoResponse transitarComoRestaurante(UUID dono, UUID codigo, StatusPedido novo, String motivo) {
        var restaurante = restaurantes.buscarDoDono(dono);
        var pedido = repository.buscarDoRestaurante(codigo, restaurante.getId()).orElseThrow(PedidoService::naoEncontrado);
        return transitar(pedido, novo, Ator.RESTAURANTE, restaurante.getUsuario().getId(), motivo, true);
    }

    /** Aplica a transição, cancela o pagamento em dinheiro se for o caso e detecta conflito de concorrência. */
    private PedidoResponse transitar(Pedido pedido, StatusPedido novo, Ator ator, Long usuarioId, String motivo,
            boolean incluirCliente) {
        pedido.avancarPara(novo, ator, usuarioId, motivo);
        if (novo == StatusPedido.CANCELADO) {
            pagamentos.cancelarDoPedido(pedido.getId());
        }
        try {
            repository.flush();
        } catch (PersistenceException e) {
            if (Violacoes.ehConcorrencia(e)) {
                throw NegocioException.conflito("O pedido foi alterado por outra operação. Consulte-o e tente novamente.");
            }
            throw e;
        }
        LOG.infof("Pedido %s agora está %s", pedido.getCodigo(), novo);
        return resposta(pedido, incluirCliente);
    }

    private PedidoResponse resposta(Pedido pedido, boolean incluirCliente) {
        return PedidoResponse.de(pedido, pagamentos.buscarPorPedido(pedido.getId()).orElse(null), incluirCliente);
    }

    private Pedido pedidoDoCliente(UUID usuario, UUID codigo) {
        var cliente = clientes.buscarPorUsuario(usuario);
        return repository.buscarDoCliente(codigo, cliente.getId()).orElseThrow(PedidoService::naoEncontrado);
    }

    private Pedido pedidoDoRestaurante(UUID dono, UUID codigo) {
        var restaurante = restaurantes.buscarDoDono(dono);
        return repository.buscarDoRestaurante(codigo, restaurante.getId()).orElseThrow(PedidoService::naoEncontrado);
    }

    private static Endereco copiaDe(Endereco e) {
        return new Endereco(e.getLogradouro(), e.getNumero(), e.getComplemento(), e.getBairro(), e.getCidade(),
                e.getUf(), e.getCep());
    }

    private static NegocioException naoEncontrado() {
        return NegocioException.naoEncontrado("Pedido não encontrado.");
    }
}
