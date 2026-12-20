package br.com.juliherms.restaurante.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

@Entity
@Table(name = "produto")
public class Produto {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private UUID codigo;
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "categoria_id")
    private Categoria categoria;
    private String nome;
    private String descricao;
    private BigDecimal preco;
    private boolean disponivel;

    protected Produto() {
    }

    public Produto(Categoria categoria, String nome, String descricao, BigDecimal preco, boolean disponivel) {
        this.codigo = UUID.randomUUID();
        this.categoria = categoria;
        this.nome = nome;
        this.descricao = descricao;
        this.preco = preco.setScale(2, RoundingMode.HALF_EVEN);
        this.disponivel = disponivel;
    }

    public Long getId() { return id; }
    public UUID getCodigo() { return codigo; }
    public Categoria getCategoria() { return categoria; }
    public String getNome() { return nome; }
    public String getDescricao() { return descricao; }
    public BigDecimal getPreco() { return preco; }
    public boolean isDisponivel() { return disponivel; }

    public void atualizar(Categoria categoria, String nome, String descricao, BigDecimal preco, boolean disponivel) {
        this.categoria = categoria;
        this.nome = nome;
        this.descricao = descricao;
        this.preco = preco.setScale(2, RoundingMode.HALF_EVEN);
        this.disponivel = disponivel;
    }
}
