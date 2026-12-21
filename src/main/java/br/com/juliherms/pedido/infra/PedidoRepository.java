package br.com.juliherms.pedido.infra;

import br.com.juliherms.pedido.domain.Pedido;
import br.com.juliherms.pedido.domain.StatusPedido;
import br.com.juliherms.shared.Pagina;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import io.quarkus.panache.common.Page;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.HashMap;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class PedidoRepository implements PanacheRepository<Pedido> {

    public Optional<Pedido> buscarPorCodigo(UUID codigo) {
        return find("codigo", codigo).firstResultOptional();
    }

    /** Só encontra pedidos do cliente informado: de outro cliente, o pedido "não existe". */
    public Optional<Pedido> buscarDoCliente(UUID codigo, Long clienteId) {
        return find("codigo = ?1 and cliente.id = ?2", codigo, clienteId).firstResultOptional();
    }

    /** O restaurante só enxerga pedidos já pagos: AGUARDANDO_PAGAMENTO "não existe" para ele. */
    public Optional<Pedido> buscarDoRestaurante(UUID codigo, Long restauranteId) {
        return find("codigo = ?1 and restaurante.id = ?2 and status <> ?3", codigo, restauranteId,
                StatusPedido.AGUARDANDO_PAGAMENTO).firstResultOptional();
    }

    /** Filtros opcionais; do mais novo para o mais antigo. */
    public Pagina<Pedido> listar(Long clienteId, Long restauranteId, StatusPedido status, int pagina, int tamanho) {
        var condicoes = new java.util.ArrayList<String>();
        var params = new HashMap<String, Object>();
        if (clienteId != null) {
            condicoes.add("cliente.id = :clienteId");
            params.put("clienteId", clienteId);
        }
        if (restauranteId != null) {
            condicoes.add("restaurante.id = :restauranteId");
            params.put("restauranteId", restauranteId);
            condicoes.add("status <> :aguardando");
            params.put("aguardando", StatusPedido.AGUARDANDO_PAGAMENTO);
        }
        if (status != null) {
            condicoes.add("status = :status");
            params.put("status", status);
        }
        String where = condicoes.isEmpty() ? "" : String.join(" and ", condicoes) + " ";
        var q = find(where + "order by criadoEm desc, id desc", params);
        return new Pagina<>(q.page(Page.of(pagina, tamanho)).list(), pagina, tamanho, q.count());
    }

    /** Pedidos prontos para retirada de todos os restaurantes, do mais antigo para o mais novo. */
    public Pagina<Pedido> listarProntos(int pagina, int tamanho) {
        var q = find("status = ?1 order by criadoEm asc, id asc", StatusPedido.PRONTO_PARA_RETIRADA);
        return new Pagina<>(q.page(Page.of(pagina, tamanho)).list(), pagina, tamanho, q.count());
    }

    /** Só encontra pedidos atribuídos ao entregador: de outro, o pedido "não existe". */
    public Optional<Pedido> buscarDoEntregador(UUID codigo, Long entregadorId) {
        return find("codigo = ?1 and entregador.id = ?2", codigo, entregadorId).firstResultOptional();
    }

    /** Entregas do entregador (inclusive canceladas e entregues), do mais novo para o mais antigo. */
    public Pagina<Pedido> listarDoEntregador(Long entregadorId, StatusPedido status, int pagina, int tamanho) {
        var q = status == null
                ? find("entregador.id = ?1 order by criadoEm desc, id desc", entregadorId)
                : find("entregador.id = ?1 and status = ?2 order by criadoEm desc, id desc", entregadorId, status);
        return new Pagina<>(q.page(Page.of(pagina, tamanho)).list(), pagina, tamanho, q.count());
    }

    /** Códigos das reservas (ainda não retiradas) feitas até o instante limite, para o job de expiração. */
    public java.util.List<UUID> codigosComReservaAte(java.time.OffsetDateTime limite) {
        return getEntityManager()
                .createQuery("select p.codigo from Pedido p where p.status = :status and p.reservadoEm <= :limite order by p.reservadoEm", UUID.class)
                .setParameter("status", StatusPedido.ENTREGADOR_ATRIBUIDO)
                .setParameter("limite", limite)
                .getResultList();
    }
}
