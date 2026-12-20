package br.com.juliherms.pedido.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;

@Entity
@Table(name = "historico_status_pedido")
public class HistoricoStatusPedido {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "pedido_id")
    private Pedido pedido;
    @Enumerated(EnumType.STRING)
    private StatusPedido statusAnterior;
    @Enumerated(EnumType.STRING)
    private StatusPedido statusNovo;
    @Enumerated(EnumType.STRING)
    private Ator alteradoPor;
    /** Uso interno: a API devolve só o perfil de quem alterou, nunca o id do usuário. */
    private Long alteradoPorUsuarioId;
    private String motivo;
    private OffsetDateTime alteradoEm;

    protected HistoricoStatusPedido() {
    }

    HistoricoStatusPedido(Pedido pedido, StatusPedido anterior, StatusPedido novo, Ator ator, Long usuarioId,
            String motivo) {
        this.pedido = pedido;
        this.statusAnterior = anterior;
        this.statusNovo = novo;
        this.alteradoPor = ator;
        this.alteradoPorUsuarioId = usuarioId;
        this.motivo = motivo == null || motivo.isBlank() ? null : motivo.trim();
        this.alteradoEm = OffsetDateTime.now();
    }

    public Long getId() { return id; }
    public StatusPedido getStatusAnterior() { return statusAnterior; }
    public StatusPedido getStatusNovo() { return statusNovo; }
    public Ator getAlteradoPor() { return alteradoPor; }
    public Long getAlteradoPorUsuarioId() { return alteradoPorUsuarioId; }
    public String getMotivo() { return motivo; }
    public OffsetDateTime getAlteradoEm() { return alteradoEm; }
}
