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

@Entity
@Table(name = "pagamento")
public class Pagamento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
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

    protected Pagamento() {
    }

    /** Dinheiro na entrega: fica PENDENTE; sem processamento. Se informado, o troco deve cobrir o valor. */
    /** O troco informado precisa cobrir o total; validado antes de gravar o pedido. */
    public static void validarTroco(BigDecimal total, BigDecimal trocoPara) {
        if (trocoPara != null && trocoPara.compareTo(total) < 0) {
            throw NegocioException.regraViolada("O valor para troco deve ser maior ou igual ao total do pedido.");
        }
    }

    public static Pagamento dinheiro(Long pedidoId, BigDecimal valor, BigDecimal trocoPara) {
        validarTroco(valor, trocoPara);
        var p = new Pagamento();
        p.pedidoId = pedidoId;
        p.forma = FormaPagamento.DINHEIRO;
        p.status = StatusPagamento.PENDENTE;
        p.valor = valor.setScale(2, RoundingMode.HALF_EVEN);
        p.trocoPara = trocoPara == null ? null : trocoPara.setScale(2, RoundingMode.HALF_EVEN);
        return p;
    }

    /** Pagamento em dinheiro ainda pendente vira CANCELADO quando o pedido é cancelado. */
    public void cancelar() {
        if (status == StatusPagamento.PENDENTE) {
            status = StatusPagamento.CANCELADO;
        }
    }

    public Long getId() { return id; }
    public Long getPedidoId() { return pedidoId; }
    public FormaPagamento getForma() { return forma; }
    public StatusPagamento getStatus() { return status; }
    public BigDecimal getValor() { return valor; }
    public BigDecimal getTrocoPara() { return trocoPara; }
}
