package br.com.juliherms.restaurante.domain;

import br.com.juliherms.auth.domain.Usuario;
import br.com.juliherms.shared.Endereco;
import br.com.juliherms.shared.NegocioException;
import br.com.juliherms.shared.StatusAprovacao;
import jakarta.persistence.CascadeType;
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
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

@Entity
@Table(name = "restaurante")
public class Restaurante {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private UUID codigo;
    @OneToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "usuario_id")
    private Usuario usuario;
    private String nome;
    private String cnpj;
    @OneToOne(cascade = CascadeType.ALL, fetch = FetchType.EAGER)
    @JoinColumn(name = "endereco_id")
    private Endereco endereco;
    private BigDecimal taxaEntrega;
    @Enumerated(EnumType.STRING)
    private StatusAprovacao status;
    private boolean aberto;

    protected Restaurante() {
    }

    public Restaurante(Usuario usuario, String nome, String cnpj, Endereco endereco, BigDecimal taxaEntrega) {
        this.codigo = UUID.randomUUID();
        this.usuario = usuario;
        this.nome = nome;
        this.cnpj = cnpj;
        this.endereco = endereco;
        this.taxaEntrega = taxaEntrega.setScale(2, RoundingMode.HALF_EVEN);
        this.status = StatusAprovacao.PENDENTE_APROVACAO;
        this.aberto = false;
    }

    public Long getId() { return id; }
    public UUID getCodigo() { return codigo; }
    public Usuario getUsuario() { return usuario; }
    public String getNome() { return nome; }
    public String getCnpj() { return cnpj; }
    public Endereco getEndereco() { return endereco; }
    public BigDecimal getTaxaEntrega() { return taxaEntrega; }
    public StatusAprovacao getStatus() { return status; }
    public boolean isAberto() { return aberto; }

    /** Só um restaurante aprovado (ATIVO) pode abrir. */
    public void abrir() {
        if (status != StatusAprovacao.ATIVO) {
            throw NegocioException.regraViolada("Só um restaurante ATIVO pode ser aberto.");
        }
        this.aberto = true;
    }

    public void fechar() {
        this.aberto = false;
    }

    /**
     * PENDENTE_APROVACAO pode ir para ATIVO ou BLOQUEADO; ATIVO e BLOQUEADO alternam entre si.
     * Nunca volta a PENDENTE_APROVACAO. Bloquear fecha o restaurante; reativar não reabre.
     */
    public void alterarStatus(StatusAprovacao novo) {
        if (novo == status) {
            throw NegocioException.conflito("O restaurante já está " + status + ".");
        }
        if (novo == StatusAprovacao.PENDENTE_APROVACAO) {
            throw NegocioException.conflito("Um restaurante não volta para PENDENTE_APROVACAO.");
        }
        this.status = novo;
        if (novo == StatusAprovacao.BLOQUEADO) {
            this.aberto = false;
        }
    }
}
