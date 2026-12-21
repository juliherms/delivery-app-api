package br.com.juliherms.entrega.domain;

import br.com.juliherms.auth.domain.Usuario;
import br.com.juliherms.shared.NegocioException;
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

    /**
     * O Admin faz PENDENTE_APROVACAO → ATIVO | BLOQUEADO e ATIVO ↔ BLOQUEADO; nunca volta a pendente.
     * Bloquear desliga a disponibilidade (impede aceites novos) mas não mexe nas entregas em andamento.
     */
    public void alterarStatus(StatusAprovacao novo) {
        if (novo == status) {
            throw NegocioException.conflito("O entregador já está " + status + ".");
        }
        if (novo == StatusAprovacao.PENDENTE_APROVACAO) {
            throw NegocioException.conflito("Um entregador não volta para PENDENTE_APROVACAO.");
        }
        this.status = novo;
        if (novo == StatusAprovacao.BLOQUEADO) {
            this.disponivel = false;
        }
    }

    /** Só entregador aprovado liga ou desliga a disponibilidade. */
    public void alterarDisponibilidade(boolean disponivel) {
        if (status != StatusAprovacao.ATIVO) {
            throw NegocioException.regraViolada("Só um entregador aprovado pode alterar a disponibilidade.");
        }
        this.disponivel = disponivel;
    }

    /** Listar e aceitar entregas exigem entregador aprovado e disponível. */
    public void exigirApto() {
        if (status != StatusAprovacao.ATIVO) {
            throw NegocioException.regraViolada("O entregador não está aprovado.");
        }
        if (!disponivel) {
            throw NegocioException.regraViolada("O entregador não está disponível.");
        }
    }

    public Long getId() { return id; }
    public UUID getCodigo() { return codigo; }
    public Usuario getUsuario() { return usuario; }
    public String getCpf() { return cpf; }
    public String getVeiculo() { return veiculo; }
    public StatusAprovacao getStatus() { return status; }
    public boolean isDisponivel() { return disponivel; }
}
