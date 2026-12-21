package br.com.juliherms.pagamento.application;

import br.com.juliherms.pagamento.domain.Bandeira;
import br.com.juliherms.pagamento.domain.FormaPagamento;
import br.com.juliherms.pagamento.domain.Pagamento;
import br.com.juliherms.pagamento.domain.PagamentoAprovado;
import br.com.juliherms.pagamento.domain.PagamentoExpirado;
import br.com.juliherms.pagamento.domain.PagamentoRecusado;
import br.com.juliherms.pagamento.domain.ProcessadorPagamento;
import br.com.juliherms.pagamento.domain.ResultadoPagamento;
import br.com.juliherms.pagamento.domain.StatusPagamento;
import br.com.juliherms.pagamento.infra.PagamentoRepository;
import br.com.juliherms.shared.NegocioException;
import br.com.juliherms.shared.PedidoEntregue;
import br.com.juliherms.shared.Violacoes;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.PersistenceException;
import jakarta.transaction.Transactional;
import jakarta.transaction.Transactional.TxType;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jboss.logging.Logger;

/**
 * Casos de uso de pagamento. Aprovação, recusa e expiração viram eventos CDI: o módulo de pedido reage a eles, e este
 * módulo não conhece o pedido.
 */
@ApplicationScoped
public class PagamentoService {

    private static final Logger LOG = Logger.getLogger(PagamentoService.class);

    private final PagamentoRepository repository;
    private final Instance<ProcessadorPagamento> processadores;
    private final PixConfig pix;
    private final Event<PagamentoAprovado> aprovado;
    private final Event<PagamentoRecusado> recusado;
    private final Event<PagamentoExpirado> expirado;

    public PagamentoService(PagamentoRepository repository, Instance<ProcessadorPagamento> processadores, PixConfig pix,
            Event<PagamentoAprovado> aprovado, Event<PagamentoRecusado> recusado, Event<PagamentoExpirado> expirado) {
        this.repository = repository;
        this.processadores = processadores;
        this.pix = pix;
        this.aprovado = aprovado;
        this.recusado = recusado;
        this.expirado = expirado;
    }

    @Transactional
    public Pagamento criarDinheiro(Long pedidoId, BigDecimal valor, BigDecimal trocoPara) {
        var pagamento = Pagamento.dinheiro(pedidoId, valor, trocoPara);
        repository.persist(pagamento);
        return pagamento;
    }

    /** Gera o código PIX e deixa o pagamento PENDENTE; a aprovação vem do job ou da simulação. */
    @Transactional
    public Pagamento criarPix(Long pedidoId, BigDecimal valor) {
        var pagamento = Pagamento.pix(pedidoId, valor, pix.validade());
        repository.persist(pagamento);
        processar(pagamento);
        return pagamento;
    }

    /**
     * Aprovação síncrona (simulada). Recebe só os 4 últimos dígitos e a bandeira: o número completo e o CVV morrem na
     * borda da API e nunca chegam à persistência nem aos logs.
     */
    @Transactional
    public Pagamento criarCartao(Long pedidoId, BigDecimal valor, String ultimos4Digitos, Bandeira bandeira) {
        var pagamento = Pagamento.cartao(pedidoId, valor, ultimos4Digitos, bandeira);
        repository.persist(pagamento);
        processar(pagamento);
        return pagamento;
    }

    private void processar(Pagamento pagamento) {
        ResultadoPagamento resultado = processadorPara(pagamento.getForma()).processar(pagamento);
        pagamento.aplicar(resultado);
        switch (pagamento.getStatus()) {
            case APROVADO -> aprovado.fire(new PagamentoAprovado(pagamento.getPedidoId()));
            case RECUSADO -> recusado.fire(new PagamentoRecusado(pagamento.getPedidoId()));
            default -> {
            }
        }
    }

    private ProcessadorPagamento processadorPara(FormaPagamento forma) {
        return processadores.stream().filter(p -> p.suporta(forma)).findFirst()
                .orElseThrow(() -> new IllegalStateException("Sem processador para " + forma));
    }

    /** Simulação e job: aprova o PIX pendente. Qualquer outro caso é 409. */
    @Transactional
    public void aprovarPix(UUID codigo) {
        var pagamento = buscarPorCodigo(codigo).orElseThrow(() -> NegocioException.naoEncontrado("Pagamento não encontrado."));
        pagamento.aprovarPix("SIM-" + UUID.randomUUID().toString().substring(0, 12));
        aprovado.fire(new PagamentoAprovado(pagamento.getPedidoId()));
        descarregar();
    }

    /** Pedido cancelado: pendente vira CANCELADO e aprovado é estornado. */
    @Transactional
    public void cancelarDoPedido(Long pedidoId) {
        repository.buscarPorPedido(pedidoId).ifPresent(Pagamento::aoCancelarPedido);
    }

    /** Pedido entregue: o dinheiro pendente vira PAGO. Roda na transação de quem disparou o evento. */
    void aoPedidoEntregue(@Observes PedidoEntregue evento) {
        repository.buscarPorPedido(evento.pedidoId()).ifPresent(Pagamento::aoEntregarPedido);
    }

    @Transactional
    public Optional<Pagamento> buscarPorPedido(Long pedidoId) {
        return repository.buscarPorPedido(pedidoId);
    }

    /** Um pagamento por pedido, numa única consulta (evita N+1 nas listagens de entrega). */
    @Transactional
    public java.util.Map<Long, Pagamento> buscarPorPedidos(java.util.Collection<Long> pedidoIds) {
        return repository.buscarPorPedidos(pedidoIds).stream()
                .collect(java.util.stream.Collectors.toMap(Pagamento::getPedidoId, p -> p));
    }

    @Transactional
    public Optional<Pagamento> buscarPorCodigo(UUID codigo) {
        return repository.buscarPorCodigo(codigo);
    }

    // ---------- job de PIX

    @Transactional
    public List<UUID> codigosPixPendentes() {
        return repository.codigosPixPendentes();
    }

    /**
     * Decide o destino de um PIX pendente num instante dado: expira se o prazo acabou; senão, aprova se a aprovação
     * automática estiver ligada e o atraso já passou. Cada PIX roda na própria transação, para o conflito de um não
     * derrubar os outros.
     */
    @Transactional(TxType.REQUIRES_NEW)
    public void processarPix(UUID codigo, OffsetDateTime agora) {
        var pagamento = repository.buscarPorCodigo(codigo).orElse(null);
        if (pagamento == null || pagamento.getForma() != FormaPagamento.PIX
                || pagamento.getStatus() != StatusPagamento.PENDENTE) {
            return;
        }
        if (pagamento.venceu(agora)) {
            pagamento.expirar();
            expirado.fire(new PagamentoExpirado(pagamento.getPedidoId()));
            LOG.infof("PIX expirado pagamento=%s", pagamento.getCodigo());
        } else if (pix.aprovacaoAutomatica() && !pagamento.getCriadoEm().plus(pix.atrasoAprovacao()).isAfter(agora)) {
            pagamento.aprovarPix("SIM-" + UUID.randomUUID().toString().substring(0, 12));
            aprovado.fire(new PagamentoAprovado(pagamento.getPedidoId()));
            LOG.infof("PIX aprovado pagamento=%s", pagamento.getCodigo());
        } else {
            return;
        }
        descarregar();
    }

    /** Envia as alterações já, para um conflito de versão virar 409 aqui e não estourar no commit. */
    private void descarregar() {
        try {
            repository.flush();
        } catch (PersistenceException e) {
            if (Violacoes.ehConcorrencia(e)) {
                throw NegocioException.conflito("O pagamento foi alterado por outra operação. Consulte o pedido e tente novamente.");
            }
            throw e;
        }
    }
}
