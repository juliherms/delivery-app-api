package br.com.juliherms.pedido.application;

import br.com.juliherms.auth.application.UsuarioService;
import br.com.juliherms.cliente.application.ClienteService;
import br.com.juliherms.entrega.domain.Entregador;
import br.com.juliherms.pagamento.application.PagamentoService;
import br.com.juliherms.pagamento.domain.Bandeira;
import br.com.juliherms.pagamento.domain.FormaPagamento;
import br.com.juliherms.pagamento.domain.Pagamento;
import br.com.juliherms.pagamento.domain.PagamentoAprovado;
import br.com.juliherms.pagamento.domain.PagamentoExpirado;
import br.com.juliherms.pagamento.domain.PagamentoRecusado;
import br.com.juliherms.pedido.api.CriarPedidoRequest;
import br.com.juliherms.pedido.api.EstadoAtualResponse;
import br.com.juliherms.pedido.api.PedidoResponse;
import br.com.juliherms.pedido.api.PedidoResumoResponse;
import br.com.juliherms.pedido.api.StatusPedidoResponse;
import br.com.juliherms.pedido.api.TransicaoResponse;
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
import br.com.juliherms.shared.PedidoEntregue;
import br.com.juliherms.shared.StatusAprovacao;
import br.com.juliherms.shared.Violacoes;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.persistence.PersistenceException;
import jakarta.transaction.Transactional;
import java.time.Duration;
import java.time.OffsetDateTime;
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
    private final Event<PedidoEntregue> entregue;
    private final Event<PedidoStatusAlterado> alterado;

    public PedidoService(PedidoRepository repository, ClienteService clientes, RestauranteService restaurantes,
            CardapioService cardapio, PagamentoService pagamentos, UsuarioService usuarios,
            Event<PedidoEntregue> entregue, Event<PedidoStatusAlterado> alterado) {
        this.repository = repository;
        this.clientes = clientes;
        this.restaurantes = restaurantes;
        this.cardapio = cardapio;
        this.pagamentos = pagamentos;
        this.usuarios = usuarios;
        this.entregue = entregue;
        this.alterado = alterado;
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
        descarregar();
        anunciar(pedido);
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

    /** Aplica a transição pedida pelo restaurante, cliente ou Admin e devolve o pedido. */
    private PedidoResponse transitar(Pedido pedido, StatusPedido novo, Ator ator, Long usuarioId, String motivo,
            boolean incluirCliente) {
        aplicar(pedido, novo, () -> pedido.avancarPara(novo, ator, usuarioId, motivo));
        return resposta(pedido, incluirCliente);
    }

    /**
     * Executa a mudança, cancela ou estorna o pagamento se o pedido foi cancelado, avisa a entrega ao pagamento (dinheiro
     * vira PAGO) e detecta conflito de concorrência. Tudo na transação do chamador.
     */
    private void aplicar(Pedido pedido, StatusPedido novo, Runnable mudanca) {
        mudanca.run();
        if (novo == StatusPedido.CANCELADO) {
            pagamentos.cancelarDoPedido(pedido.getId());
        }
        if (novo == StatusPedido.ENTREGUE) {
            entregue.fire(new PedidoEntregue(pedido.getId()));
        }
        descarregar();
        anunciar(pedido);
        LOG.infof("Pedido %s agora está %s", pedido.getCodigo(), novo);
    }

    /** Envia as alterações já: um conflito de versão vira 409 aqui, e a versão do pedido já está atualizada para o evento. */
    private void descarregar() {
        try {
            repository.flush();
        } catch (PersistenceException e) {
            if (Violacoes.ehConcorrencia(e)) {
                throw NegocioException.conflito("O pedido foi alterado por outra operação. Consulte-o e tente novamente.");
            }
            throw e;
        }
    }

    /** Avisa o acompanhamento da transição recém-feita. Os observadores só rodam depois do commit (sem rollback, sem evento). */
    private void anunciar(Pedido pedido) {
        var h = pedido.getHistorico().get(pedido.getHistorico().size() - 1);
        alterado.fire(new PedidoStatusAlterado(pedido.getCodigo(), pedido.getVersion(), h.getStatusNovo(),
                new TransicaoResponse(pedido.getCodigo(), h.getStatusAnterior(), h.getStatusNovo(), h.getAlteradoPor(),
                        h.getMotivo(), h.getAlteradoEm(), PedidoResponse.EntregadorRef.de(pedido))));
    }

    /** Estado atual para abrir o acompanhamento; só o cliente dono (de outro, o pedido "não existe"). */
    @Transactional
    public EstadoInicial estadoParaAcompanhamento(UUID usuario, UUID codigo) {
        var pedido = pedidoDoCliente(usuario, codigo);
        var ultimo = pedido.getHistorico().get(pedido.getHistorico().size() - 1);
        return new EstadoInicial(new EstadoAtualResponse(pedido.getCodigo(), pedido.getStatus(),
                PedidoResponse.EntregadorRef.de(pedido), ultimo.getAlteradoEm()), pedido.getVersion());
    }

    public record EstadoInicial(EstadoAtualResponse estado, long versao) {
    }

    // ---------- entrega (entidades devolvidas dentro da transação do EntregaService)

    @Transactional
    public Pagina<Pedido> prontosParaRetirada(int pagina, int tamanho) {
        return repository.listarProntos(pagina, tamanho);
    }

    /** Aceite: reserva o pedido para o entregador. O lock otimista barra o aceite duplo (um 200 e um 409). */
    @Transactional
    public Pedido reservar(Entregador entregador, UUID codigo) {
        var pedido = repository.buscarPorCodigo(codigo).orElseThrow(PedidoService::naoEncontrado);
        aplicar(pedido, StatusPedido.ENTREGADOR_ATRIBUIDO, () -> pedido.reservar(entregador));
        return pedido;
    }

    @Transactional
    public Pedido retirar(Long entregadorId, Long usuarioId, UUID codigo) {
        var pedido = pedidoDoEntregador(entregadorId, codigo);
        aplicar(pedido, StatusPedido.SAIU_PARA_ENTREGA,
                () -> pedido.avancarPara(StatusPedido.SAIU_PARA_ENTREGA, Ator.ENTREGADOR, usuarioId, null));
        return pedido;
    }

    @Transactional
    public Pedido entregar(Long entregadorId, Long usuarioId, UUID codigo) {
        var pedido = pedidoDoEntregador(entregadorId, codigo);
        aplicar(pedido, StatusPedido.ENTREGUE,
                () -> pedido.avancarPara(StatusPedido.ENTREGUE, Ator.ENTREGADOR, usuarioId, null));
        return pedido;
    }

    /** Desistência antes da retirada: o pedido volta à lista e perde o vínculo com o entregador. */
    @Transactional
    public Pedido desistir(Long entregadorId, Long usuarioId, UUID codigo, String motivo) {
        var pedido = pedidoDoEntregador(entregadorId, codigo);
        aplicar(pedido, StatusPedido.PRONTO_PARA_RETIRADA,
                () -> pedido.liberarReserva(Ator.ENTREGADOR, usuarioId, motivo));
        return pedido;
    }

    @Transactional
    public Pedido detalheDoEntregador(Long entregadorId, UUID codigo) {
        return pedidoDoEntregador(entregadorId, codigo);
    }

    @Transactional
    public Pagina<Pedido> listarDoEntregador(Long entregadorId, StatusPedido status, int pagina, int tamanho) {
        return repository.listarDoEntregador(entregadorId, status, pagina, tamanho);
    }

    private Pedido pedidoDoEntregador(Long entregadorId, UUID codigo) {
        return repository.buscarDoEntregador(codigo, entregadorId).orElseThrow(PedidoService::naoEncontrado);
    }

    // ---------- expiração da reserva (job)

    @Transactional
    public java.util.List<UUID> codigosComReservaVencida(OffsetDateTime agora, Duration validade) {
        return repository.codigosComReservaAte(agora.minus(validade));
    }

    /**
     * Devolve à lista uma reserva não retirada que passou do prazo. Cada pedido roda na própria transação: se a retirada
     * vencer a corrida, o conflito derruba só esta tentativa e o pedido segue em SAIU_PARA_ENTREGA.
     */
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void liberarReservaExpirada(UUID codigo, OffsetDateTime agora, Duration validade) {
        var pedido = repository.buscarPorCodigo(codigo).orElse(null);
        if (pedido == null || pedido.getStatus() != StatusPedido.ENTREGADOR_ATRIBUIDO || pedido.getReservadoEm() == null
                || pedido.getReservadoEm().plus(validade).isAfter(agora)) {
            return;
        }
        aplicar(pedido, StatusPedido.PRONTO_PARA_RETIRADA,
                () -> pedido.liberarReserva(Ator.SISTEMA, null, "reserva expirada"));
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
