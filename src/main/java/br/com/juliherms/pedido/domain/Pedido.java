package br.com.juliherms.pedido.domain;

import br.com.juliherms.cliente.domain.Cliente;
import br.com.juliherms.entrega.domain.Entregador;
import br.com.juliherms.pagamento.domain.FormaPagamento;
import br.com.juliherms.restaurante.domain.Restaurante;
import br.com.juliherms.shared.Endereco;
import br.com.juliherms.shared.NegocioException;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "pedido")
public class Pedido {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private UUID codigo;
    /** Lock otimista: duas transições concorrentes terminam em uma vitória e um conflito. */
    @Version
    private Long version;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cliente_id")
    private Cliente cliente;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "restaurante_id")
    private Restaurante restaurante;
    /** Quem reservou a entrega; limpo se o entregador desiste ou a reserva expira. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "entregador_id")
    private Entregador entregador;
    private OffsetDateTime reservadoEm;
    @OneToOne(cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    @JoinColumn(name = "endereco_entrega_id")
    private Endereco enderecoEntrega;
    @Enumerated(EnumType.STRING)
    private FormaPagamento formaPagamento;
    @Enumerated(EnumType.STRING)
    private StatusPedido status;
    private BigDecimal subtotal;
    private BigDecimal taxaEntrega;
    private BigDecimal total;
    private OffsetDateTime criadoEm;
    @OneToMany(mappedBy = "pedido", cascade = CascadeType.ALL)
    @OrderBy("id")
    private List<ItemPedido> itens = new ArrayList<>();
    @OneToMany(mappedBy = "pedido", cascade = CascadeType.ALL)
    @OrderBy("id")
    private List<HistoricoStatusPedido> historico = new ArrayList<>();

    protected Pedido() {
    }

    /**
     * O pedido em dinheiro nasce CONFIRMADO; PIX e cartão nascem AGUARDANDO_PAGAMENTO até o pagamento ser processado.
     * Preço, nome, taxa e endereço são copiados (snapshot).
     */
    public static Pedido criar(Cliente cliente, Restaurante restaurante, Endereco enderecoEntrega,
            FormaPagamento forma, List<ItemPedido> itens) {
        var p = new Pedido();
        p.codigo = UUID.randomUUID();
        p.cliente = cliente;
        p.restaurante = restaurante;
        p.enderecoEntrega = enderecoEntrega;
        p.formaPagamento = forma;
        p.status = forma == FormaPagamento.DINHEIRO ? StatusPedido.CONFIRMADO : StatusPedido.AGUARDANDO_PAGAMENTO;
        p.criadoEm = OffsetDateTime.now();
        for (var item : itens) {
            item.vincular(p);
            p.itens.add(item);
        }
        p.subtotal = itens.stream().map(ItemPedido::getSubtotal).reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_EVEN);
        p.taxaEntrega = restaurante.getTaxaEntrega();
        p.total = p.subtotal.add(p.taxaEntrega).setScale(2, RoundingMode.HALF_EVEN);
        p.historico.add(new HistoricoStatusPedido(p, null, p.status, Ator.CLIENTE,
                cliente.getUsuario().getId(), null));
        return p;
    }

    /**
     * Única porta de mudança de status. Transição fora da tabela retorna 409; cancelar exige motivo.
     * A posse do pedido (cliente ou restaurante dono) é verificada antes, no service.
     */
    public void avancarPara(StatusPedido novo, Ator ator, Long usuarioId, String motivo) {
        if (!permitida(status, novo, ator)) {
            throw NegocioException.conflito("Transição inválida: " + status + " → " + novo + " por " + ator + ".");
        }
        if (novo == StatusPedido.CANCELADO && (motivo == null || motivo.isBlank())) {
            throw NegocioException.requisicaoInvalida("O motivo é obrigatório para cancelar ou recusar o pedido.");
        }
        StatusPedido anterior = this.status;
        this.status = novo;
        this.historico.add(new HistoricoStatusPedido(this, anterior, novo, ator, usuarioId, motivo));
    }

    /** Aceite da entrega: reserva o pedido para o entregador (o lock otimista barra o aceite duplo). */
    public void reservar(Entregador entregador) {
        avancarPara(StatusPedido.ENTREGADOR_ATRIBUIDO, Ator.ENTREGADOR, entregador.getUsuario().getId(), null);
        this.entregador = entregador;
        this.reservadoEm = OffsetDateTime.now();
    }

    /** Desistência do entregador ou expiração da reserva: o pedido volta à lista e perde o vínculo. */
    public void liberarReserva(Ator ator, Long usuarioId, String motivo) {
        avancarPara(StatusPedido.PRONTO_PARA_RETIRADA, ator, usuarioId, motivo);
        this.entregador = null;
        this.reservadoEm = null;
    }

    public boolean atribuidoA(Long entregadorId) {
        return entregador != null && entregadorId != null && entregadorId.equals(entregador.getId());
    }

    private static boolean permitida(StatusPedido de, StatusPedido para, Ator ator) {
        return switch (para) {
            case CONFIRMADO -> ator == Ator.SISTEMA && de == StatusPedido.AGUARDANDO_PAGAMENTO;
            case EM_PREPARO -> ator == Ator.RESTAURANTE && de == StatusPedido.CONFIRMADO;
            case PRONTO_PARA_RETIRADA -> (ator == Ator.RESTAURANTE && de == StatusPedido.EM_PREPARO)
                    || ((ator == Ator.ENTREGADOR || ator == Ator.SISTEMA) && de == StatusPedido.ENTREGADOR_ATRIBUIDO);
            case ENTREGADOR_ATRIBUIDO -> ator == Ator.ENTREGADOR && de == StatusPedido.PRONTO_PARA_RETIRADA;
            case SAIU_PARA_ENTREGA -> ator == Ator.ENTREGADOR && de == StatusPedido.ENTREGADOR_ATRIBUIDO;
            case ENTREGUE -> ator == Ator.ENTREGADOR && de == StatusPedido.SAIU_PARA_ENTREGA;
            case CANCELADO -> switch (ator) {
                case CLIENTE -> de == StatusPedido.AGUARDANDO_PAGAMENTO || de == StatusPedido.CONFIRMADO;
                case RESTAURANTE -> de == StatusPedido.CONFIRMADO || de == StatusPedido.EM_PREPARO;
                case ADMIN -> de != StatusPedido.ENTREGUE && de != StatusPedido.CANCELADO;
                case SISTEMA -> de == StatusPedido.AGUARDANDO_PAGAMENTO;
                default -> false;
            };
            default -> false;
        };
    }

    public Long getId() { return id; }
    public UUID getCodigo() { return codigo; }
    public Cliente getCliente() { return cliente; }
    public Restaurante getRestaurante() { return restaurante; }
    public Endereco getEnderecoEntrega() { return enderecoEntrega; }
    public FormaPagamento getFormaPagamento() { return formaPagamento; }
    public StatusPedido getStatus() { return status; }
    public BigDecimal getSubtotal() { return subtotal; }
    public BigDecimal getTaxaEntrega() { return taxaEntrega; }
    public BigDecimal getTotal() { return total; }
    public OffsetDateTime getCriadoEm() { return criadoEm; }
    public Entregador getEntregador() { return entregador; }
    public OffsetDateTime getReservadoEm() { return reservadoEm; }
    public List<ItemPedido> getItens() { return itens; }
    public List<HistoricoStatusPedido> getHistorico() { return historico; }
    public Long getVersion() { return version; }
}
