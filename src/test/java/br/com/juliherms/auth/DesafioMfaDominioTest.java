package br.com.juliherms.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.juliherms.auth.domain.DesafioMfa;
import br.com.juliherms.auth.domain.Perfil;
import br.com.juliherms.auth.domain.Usuario;
import java.time.Duration;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;

/** Regras de estado do desafio, sem Quarkus. */
class DesafioMfaDominioTest {

    private static final OffsetDateTime AGORA = OffsetDateTime.parse("2026-12-21T10:00:00-03:00");
    private static final Duration VALIDADE = Duration.ofMinutes(10);

    private static DesafioMfa novo() {
        var usuario = new Usuario("Ana", "ana@exemplo.com", "hash", Perfil.CLIENTE);
        return new DesafioMfa(usuario, "hash-do-codigo", AGORA, VALIDADE);
    }

    @Test
    void deveExpirarNoInstanteDeExpiracaoENaoUmSegundoAntes() {
        var desafio = novo();

        assertFalse(desafio.expirado(AGORA));
        assertFalse(desafio.expirado(AGORA.plus(VALIDADE).minusNanos(1)));
        assertTrue(desafio.expirado(AGORA.plus(VALIDADE)));
        assertTrue(desafio.expirado(AGORA.plus(VALIDADE).plusSeconds(1)));
    }

    @Test
    void deveEsgotarSoQuandoAsTentativasErradasAlcancamOLimite() {
        var desafio = novo();

        for (int i = 1; i <= 4; i++) {
            desafio.registrarTentativaErrada();
            assertFalse(desafio.esgotado(5), "com " + i + " erros ainda vale");
        }
        desafio.registrarTentativaErrada();

        assertEquals(5, desafio.getTentativas());
        assertTrue(desafio.esgotado(5));
    }

    @Test
    void deveComecarSemTentativasNemExpirado() {
        var desafio = novo();

        assertEquals(0, desafio.getTentativas());
        assertFalse(desafio.esgotado(5));
        assertEquals(AGORA.plus(VALIDADE), desafio.getExpiraEm());
    }
}
