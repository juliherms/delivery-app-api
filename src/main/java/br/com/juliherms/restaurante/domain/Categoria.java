package br.com.juliherms.restaurante.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "categoria")
public class Categoria {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private UUID codigo;
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "restaurante_id")
    private Restaurante restaurante;
    private String nome;
    private Integer ordemExibicao;

    protected Categoria() {
    }

    public Categoria(Restaurante restaurante, String nome, Integer ordemExibicao) {
        this.codigo = UUID.randomUUID();
        this.restaurante = restaurante;
        this.nome = nome;
        this.ordemExibicao = ordemExibicao;
    }

    public Long getId() { return id; }
    public UUID getCodigo() { return codigo; }
    public Restaurante getRestaurante() { return restaurante; }
    public String getNome() { return nome; }
    public Integer getOrdemExibicao() { return ordemExibicao; }

    public void atualizar(String nome, Integer ordemExibicao) {
        this.nome = nome;
        this.ordemExibicao = ordemExibicao;
    }
}
