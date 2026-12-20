package br.com.juliherms.pedido.domain;

import br.com.juliherms.restaurante.domain.Produto;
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

@Entity
@Table(name = "item_pedido")
public class ItemPedido {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "pedido_id")
    private Pedido pedido;
    /** Anulável: apagar um produto já vendido não pode quebrar o histórico (o item guarda cópia de nome e preço). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "produto_id")
    private Produto produto;
    private String nomeProduto;
    private BigDecimal precoUnitario;
    private int quantidade;
    private String observacao;
    private BigDecimal subtotal;

    protected ItemPedido() {
    }

    /** Copia nome e preço do produto no momento do pedido (snapshot). */
    public static ItemPedido de(Produto produto, int quantidade, String observacao) {
        var item = new ItemPedido();
        item.produto = produto;
        item.nomeProduto = produto.getNome();
        item.precoUnitario = produto.getPreco();
        item.quantidade = quantidade;
        item.observacao = observacao == null || observacao.isBlank() ? null : observacao.trim();
        item.subtotal = produto.getPreco().multiply(BigDecimal.valueOf(quantidade)).setScale(2, RoundingMode.HALF_EVEN);
        return item;
    }

    void vincular(Pedido pedido) {
        this.pedido = pedido;
    }

    public Long getId() { return id; }
    public Produto getProduto() { return produto; }
    public String getNomeProduto() { return nomeProduto; }
    public BigDecimal getPrecoUnitario() { return precoUnitario; }
    public int getQuantidade() { return quantidade; }
    public String getObservacao() { return observacao; }
    public BigDecimal getSubtotal() { return subtotal; }
}
