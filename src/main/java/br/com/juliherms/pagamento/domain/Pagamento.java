package br.com.juliherms.pagamento.domain;

import br.com.juliherms.shared.NegocioException;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Pagamento de um pedido. Nunca guarda o número completo do cartão nem o CVV: só os 4 últimos dígitos e a bandeira.
 */
@Entity
@Table(name = "pagamento")
public class Pagamento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private UUID codigo;
    @Version
    private Long version;
    /** Referência por id (e não por entidade) para o módulo de pagamento não depender do de pedido. */
    private Long pedidoId;
    @Enumerated(EnumType.STRING)
    private FormaPagamento forma;
    @Enumerated(EnumType.STRING)
    private StatusPagamento status;
    private BigDecimal valor;
    private BigDecimal trocoPara;
    private String codigoPix;
    private OffsetDateTime expiraEm;
    private String ultimos4Digitos;
    @Enumerated(EnumType.STRING)
    private Bandeira bandeira;
    private String transacaoId;
    private OffsetDateTime criadoEm;

    protected Pagamento() {
    }

    /** O troco informado precisa cobrir o total; validado antes de gravar o pedido. */
    public static void validarTroco(BigDecimal total, BigDecimal trocoPara) {
        if (trocoPara != null && trocoPara.compareTo(total) < 0) {
            throw NegocioException.regraViolada("O valor para troco deve ser maior ou igual ao total do pedido.");
        }
    }

    private static Pagamento novo(Long pedidoId, FormaPagamento forma, BigDecimal valor) {
        var p = new Pagamento();
        p.codigo = UUID.randomUUID();
        p.pedidoId = pedidoId;
        p.forma = forma;
        p.status = StatusPagamento.PENDENTE;
        p.valor = valor.setScale(2, RoundingMode.HALF_EVEN);
        p.criadoEm = OffsetDateTime.now();
        return p;
    }

    /** Dinheiro na entrega: fica PENDENTE; sem processamento. Se informado, o troco deve cobrir o valor. */
    public static Pagamento dinheiro(Long pedidoId, BigDecimal valor, BigDecimal trocoPara) {
        validarTroco(valor, trocoPara);
        var p = novo(pedidoId, FormaPagamento.DINHEIRO, valor);
        p.trocoPara = trocoPara == null ? null : trocoPara.setScale(2, RoundingMode.HALF_EVEN);
        return p;
    }

    /** PIX: PENDENTE até a aprovação; expira depois de {@code validade}. */
    public static Pagamento pix(Long pedidoId, BigDecimal valor, Duration validade) {
        var p = novo(pedidoId, FormaPagamento.PIX, valor);
        p.expiraEm = p.criadoEm.plus(validade);
        return p;
    }

    /** Cartão: recebe só os 4 últimos dígitos e a bandeira (o número completo nunca entra aqui). */
    public static Pagamento cartao(Long pedidoId, BigDecimal valor, String ultimos4Digitos, Bandeira bandeira) {
        var p = novo(pedidoId, FormaPagamento.CARTAO_CREDITO, valor);
        p.ultimos4Digitos = ultimos4Digitos;
        p.bandeira = bandeira;
        return p;
    }

    /** Aplica o resultado de um processador: PENDENTE guarda o código PIX; aprovado ou recusado fecha o pagamento. */
    public void aplicar(ResultadoPagamento resultado) {
        switch (resultado.status()) {
            case PENDENTE -> this.codigoPix = resultado.codigoPix();
            case APROVADO -> {
                this.status = StatusPagamento.APROVADO;
                this.transacaoId = resultado.transacaoId();
            }
            case RECUSADO -> this.status = StatusPagamento.RECUSADO;
            default -> throw new IllegalArgumentException("Resultado não suportado: " + resultado.status());
        }
    }

    /** Aprova um PIX pendente (job ou simulação). Qualquer outro caso é conflito (409). */
    public void aprovarPix(String transacaoId) {
        exigirPixPendente();
        this.status = StatusPagamento.APROVADO;
        this.transacaoId = transacaoId;
    }

    /** O prazo do PIX acabou: PENDENTE vira EXPIRADO. */
    public void expirar() {
        exigirPixPendente();
        this.status = StatusPagamento.EXPIRADO;
    }

    private void exigirPixPendente() {
        if (forma != FormaPagamento.PIX || status != StatusPagamento.PENDENTE) {
            throw NegocioException.conflito("O pagamento não é um PIX pendente.");
        }
    }

    public boolean venceu(OffsetDateTime agora) {
        return expiraEm != null && !expiraEm.isAfter(agora);
    }

    /**
     * Pedido cancelado: pagamento pendente (dinheiro ou PIX) vira CANCELADO; aprovado é estornado (simulado, imediato).
     * Recusado, expirado e os demais permanecem como estão.
     */
    public void aoCancelarPedido() {
        if (status == StatusPagamento.PENDENTE) {
            status = StatusPagamento.CANCELADO;
        } else if (status == StatusPagamento.APROVADO) {
            status = StatusPagamento.ESTORNADO;
        }
    }

    /** Pedido entregue: o dinheiro pendente vira PAGO. PIX e cartão continuam APROVADO. */
    public void aoEntregarPedido() {
        if (forma == FormaPagamento.DINHEIRO && status == StatusPagamento.PENDENTE) {
            status = StatusPagamento.PAGO;
        }
    }

    public Long getId() { return id; }
    public UUID getCodigo() { return codigo; }
    public Long getPedidoId() { return pedidoId; }
    public FormaPagamento getForma() { return forma; }
    public StatusPagamento getStatus() { return status; }
    public BigDecimal getValor() { return valor; }
    public BigDecimal getTrocoPara() { return trocoPara; }
    public String getCodigoPix() { return codigoPix; }
    public OffsetDateTime getExpiraEm() { return expiraEm; }
    public String getUltimos4Digitos() { return ultimos4Digitos; }
    public Bandeira getBandeira() { return bandeira; }
    public String getTransacaoId() { return transacaoId; }
    public OffsetDateTime getCriadoEm() { return criadoEm; }
}
