package br.com.juliherms.entrega.domain;

import br.com.juliherms.auth.domain.Usuario;
import br.com.juliherms.shared.StatusAprovacao;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "entregador")
public class Entregador {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private UUID codigo;
    @OneToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "usuario_id")
    private Usuario usuario;
    private String cpf;
    private String veiculo;
    @Enumerated(EnumType.STRING)
    private StatusAprovacao status;
    private boolean disponivel;

    protected Entregador() {
    }

    public Entregador(Usuario usuario, String cpf, String veiculo) {
        this.codigo = UUID.randomUUID();
        this.usuario = usuario;
        this.cpf = cpf;
        this.veiculo = veiculo;
        this.status = StatusAprovacao.PENDENTE_APROVACAO;
        this.disponivel = false;
    }

    public Long getId() { return id; }
    public UUID getCodigo() { return codigo; }
    public Usuario getUsuario() { return usuario; }
    public String getCpf() { return cpf; }
    public String getVeiculo() { return veiculo; }
    public StatusAprovacao getStatus() { return status; }
    public boolean isDisponivel() { return disponivel; }
}
