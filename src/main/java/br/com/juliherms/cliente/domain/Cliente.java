package br.com.juliherms.cliente.domain;

import br.com.juliherms.auth.domain.Usuario;
import br.com.juliherms.shared.Endereco;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "cliente")
public class Cliente {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private UUID codigo;
    @OneToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "usuario_id")
    private Usuario usuario;
    private String cpf;
    private String telefone;
    @OneToMany(cascade = CascadeType.ALL, fetch = FetchType.EAGER)
    @OrderBy("id")
    @JoinTable(name = "cliente_endereco", joinColumns = @JoinColumn(name = "cliente_id"),
            inverseJoinColumns = @JoinColumn(name = "endereco_id"))
    private List<Endereco> enderecos = new ArrayList<>();

    protected Cliente() {
    }

    public Cliente(Usuario usuario, String cpf, String telefone, Endereco enderecoInicial) {
        this.codigo = UUID.randomUUID();
        this.usuario = usuario;
        this.cpf = cpf;
        this.telefone = telefone;
        this.enderecos.add(enderecoInicial);
    }

    public Long getId() { return id; }
    public UUID getCodigo() { return codigo; }
    public Usuario getUsuario() { return usuario; }
    public String getCpf() { return cpf; }
    public String getTelefone() { return telefone; }
    public List<Endereco> getEnderecos() { return enderecos; }

    public void atualizar(String nome, String telefone) {
        this.usuario.alterarNome(nome);
        this.telefone = telefone;
    }
}
