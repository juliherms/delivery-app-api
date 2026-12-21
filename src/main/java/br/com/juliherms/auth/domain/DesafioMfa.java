package br.com.juliherms.auth.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Login do cliente que passou na senha e aguarda o código de acesso enviado por e-mail.
 * Guarda só o hash do código; o código em si nunca é persistido.
 */
@Entity
@Table(name = "desafio_mfa")
public class DesafioMfa {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private UUID codigo;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id")
    private Usuario usuario;
    private String codigoHash;
    private OffsetDateTime criadoEm;
    private OffsetDateTime expiraEm;
    private OffsetDateTime ultimoEnvioEm;
    private int tentativas;
    /** Lock otimista: duas verificações concorrentes não podem consumir o mesmo desafio. */
    @Version
    private Long version;

    protected DesafioMfa() {
    }

    public DesafioMfa(Usuario usuario, String codigoHash, OffsetDateTime agora, Duration validade) {
        this.codigo = UUID.randomUUID();
        this.usuario = usuario;
        this.codigoHash = codigoHash;
        this.criadoEm = agora;
        this.expiraEm = agora.plus(validade);
        this.ultimoEnvioEm = agora;
        this.tentativas = 0;
    }

    /** O código vale até o instante de expiração, exclusive: nele e depois dele o desafio está expirado. */
    public boolean expirado(OffsetDateTime agora) {
        return !agora.isBefore(expiraEm);
    }

    /** Com {@code maximoTentativas} erros o desafio está invalidado, mesmo para o código certo. */
    public boolean esgotado(int maximoTentativas) {
        return tentativas >= maximoTentativas;
    }

    /** Um novo envio só é permitido depois do intervalo mínimo; no instante exato dele já é permitido. */
    public boolean podeReenviar(OffsetDateTime agora, Duration intervalo) {
        return !agora.isBefore(ultimoEnvioEm.plus(intervalo));
    }

    /**
     * Troca o código (o anterior deixa de valer) e reinicia a validade e o intervalo de envio.
     * As tentativas erradas acompanham o desafio, não o código: reenviar não as zera.
     */
    public void renovar(String novoCodigoHash, OffsetDateTime agora, Duration validade) {
        this.codigoHash = novoCodigoHash;
        this.expiraEm = agora.plus(validade);
        this.ultimoEnvioEm = agora;
    }

    public void registrarTentativaErrada() {
        this.tentativas++;
    }

    public Long getId() { return id; }
    public UUID getCodigo() { return codigo; }
    public Usuario getUsuario() { return usuario; }
    public String getCodigoHash() { return codigoHash; }
    public OffsetDateTime getCriadoEm() { return criadoEm; }
    public OffsetDateTime getExpiraEm() { return expiraEm; }
    public OffsetDateTime getUltimoEnvioEm() { return ultimoEnvioEm; }
    public int getTentativas() { return tentativas; }
}
