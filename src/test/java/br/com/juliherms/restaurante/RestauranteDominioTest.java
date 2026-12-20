package br.com.juliherms.restaurante;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.juliherms.auth.domain.Perfil;
import br.com.juliherms.auth.domain.Usuario;
import br.com.juliherms.restaurante.domain.Restaurante;
import br.com.juliherms.shared.Endereco;
import br.com.juliherms.shared.NegocioException;
import br.com.juliherms.shared.StatusAprovacao;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class RestauranteDominioTest {

    private static Restaurante novo() {
        var dono = new Usuario("Carla", "c@x.com", "hash", Perfil.RESTAURANTE);
        var endereco = new Endereco("Rua", "1", null, "Centro", "São Paulo", "SP", "01001000");
        return new Restaurante(dono, "Pizzaria", "11222333000181", endereco, new BigDecimal("5"));
    }

    private static Restaurante ativo() {
        var r = novo();
        r.alterarStatus(StatusAprovacao.ATIVO);
        return r;
    }

    @Test
    void devePermitirAprovarEReprovarRestaurantePendente() {
        var aprovado = novo();
        aprovado.alterarStatus(StatusAprovacao.ATIVO);
        assertEquals(StatusAprovacao.ATIVO, aprovado.getStatus());

        var reprovado = novo();
        reprovado.alterarStatus(StatusAprovacao.BLOQUEADO);
        assertEquals(StatusAprovacao.BLOQUEADO, reprovado.getStatus());
    }

    @Test
    void devePermitirAlternarEntreAtivoEBloqueado() {
        var r = ativo();
        r.alterarStatus(StatusAprovacao.BLOQUEADO);
        r.alterarStatus(StatusAprovacao.ATIVO);
        assertEquals(StatusAprovacao.ATIVO, r.getStatus());
    }

    @Test
    void deveRejeitarStatusIgualAoAtualCom409() {
        var e = assertThrows(NegocioException.class, () -> ativo().alterarStatus(StatusAprovacao.ATIVO));
        assertEquals(409, e.getStatus());
    }

    @Test
    void deveRejeitarVoltarParaPendenteCom409() {
        var e = assertThrows(NegocioException.class, () -> ativo().alterarStatus(StatusAprovacao.PENDENTE_APROVACAO));
        assertEquals(409, e.getStatus());
    }

    @Test
    void deveFecharORestauranteAoBloquear() {
        var r = ativo();
        r.abrir();
        r.alterarStatus(StatusAprovacao.BLOQUEADO);
        assertFalse(r.isAberto());
    }

    @Test
    void naoDeveReabrirSozinhoAoReativar() {
        var r = ativo();
        r.abrir();
        r.alterarStatus(StatusAprovacao.BLOQUEADO);
        r.alterarStatus(StatusAprovacao.ATIVO);
        assertFalse(r.isAberto());
    }

    @Test
    void deveAbrirSomenteQuandoAtivoCom422() {
        var pendente = novo();
        assertEquals(422, assertThrows(NegocioException.class, pendente::abrir).getStatus());
        assertFalse(pendente.isAberto());

        var bloqueado = ativo();
        bloqueado.alterarStatus(StatusAprovacao.BLOQUEADO);
        assertEquals(422, assertThrows(NegocioException.class, bloqueado::abrir).getStatus());

        var r = ativo();
        r.abrir();
        assertTrue(r.isAberto());
    }

    @Test
    void devePermitirFecharEmQualquerStatus() {
        var pendente = novo();
        pendente.fechar();
        assertFalse(pendente.isAberto());
    }
}
