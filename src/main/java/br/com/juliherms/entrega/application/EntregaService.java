package br.com.juliherms.entrega.application;

import br.com.juliherms.entrega.api.EntregaDisponivelResponse;
import br.com.juliherms.entrega.api.EntregaResponse;
import br.com.juliherms.entrega.domain.Entregador;
import br.com.juliherms.pagamento.application.PagamentoService;
import br.com.juliherms.pedido.application.PedidoService;
import br.com.juliherms.pedido.domain.Pedido;
import br.com.juliherms.pedido.domain.StatusPedido;
import br.com.juliherms.shared.Pagina;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import java.util.UUID;

/**
 * Casos de uso do entregador. A máquina de estados fica no pedido; aqui só se valida quem é o entregador (aprovado,
 * disponível) e se monta a resposta. Só o entregador atribuído age sobre uma entrega (de outro, ela "não existe").
 */
@ApplicationScoped
public class EntregaService {

    private final EntregadorService entregadores;
    private final PedidoService pedidos;
    private final PagamentoService pagamentos;

    public EntregaService(EntregadorService entregadores, PedidoService pedidos, PagamentoService pagamentos) {
        this.entregadores = entregadores;
        this.pedidos = pedidos;
        this.pagamentos = pagamentos;
    }

    @Transactional
    public Pagina<EntregaDisponivelResponse> disponiveis(UUID usuario, int pagina, int tamanho) {
        entregadores.buscarPorUsuario(usuario).exigirApto();
        return pedidos.prontosParaRetirada(pagina, tamanho).mapear(EntregaDisponivelResponse::de);
    }

    @Transactional
    public EntregaResponse aceitar(UUID usuario, UUID codigo) {
        var entregador = entregadores.buscarPorUsuario(usuario);
        entregador.exigirApto();
        return detalhe(pedidos.reservar(entregador, codigo));
    }

    /** Retirar e entregar não exigem aprovação: um entregador bloqueado conclui o que já reservou. */
    @Transactional
    public EntregaResponse retirar(UUID usuario, UUID codigo) {
        var e = entregadores.buscarPorUsuario(usuario);
        return detalhe(pedidos.retirar(e.getId(), e.getUsuario().getId(), codigo));
    }

    @Transactional
    public EntregaResponse entregar(UUID usuario, UUID codigo) {
        var e = entregadores.buscarPorUsuario(usuario);
        return detalhe(pedidos.entregar(e.getId(), e.getUsuario().getId(), codigo));
    }

    @Transactional
    public EntregaResponse desistir(UUID usuario, UUID codigo, String motivo) {
        var e = entregadores.buscarPorUsuario(usuario);
        return detalhe(pedidos.desistir(e.getId(), e.getUsuario().getId(), codigo, motivo));
    }

    @Transactional
    public EntregaResponse detalhe(UUID usuario, UUID codigo) {
        Entregador e = entregadores.buscarPorUsuario(usuario);
        return detalhe(pedidos.detalheDoEntregador(e.getId(), codigo));
    }

    @Transactional
    public Pagina<EntregaResponse> minhas(UUID usuario, StatusPedido status, int pagina, int tamanho) {
        var e = entregadores.buscarPorUsuario(usuario);
        var pagina1 = pedidos.listarDoEntregador(e.getId(), status, pagina, tamanho);
        var pagamentosPorPedido = pagamentos.buscarPorPedidos(pagina1.content().stream().map(Pedido::getId).toList());
        return pagina1.mapear(p -> EntregaResponse.de(p, pagamentosPorPedido.get(p.getId()), false));
    }

    private EntregaResponse detalhe(Pedido pedido) {
        return EntregaResponse.de(pedido, pagamentos.buscarPorPedido(pedido.getId()).orElse(null), true);
    }
}
