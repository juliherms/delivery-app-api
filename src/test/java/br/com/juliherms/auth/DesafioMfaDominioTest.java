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
    void devePermitirReenvioSoDepoisDoIntervaloMinimo() {
        var desafio = novo();
        var intervalo = Duration.ofSeconds(60);

        assertFalse(desafio.podeReenviar(AGORA, intervalo));
        assertFalse(desafio.podeReenviar(AGORA.plus(intervalo).minusNanos(1), intervalo));
        assertTrue(desafio.podeReenviar(AGORA.plus(intervalo), intervalo));
        assertTrue(desafio.podeReenviar(AGORA.plus(intervalo).plusSeconds(1), intervalo));
    }

    @Test
    void deveTrocarOCodigoRenovarAValidadeEOIntervaloSemZerarAsTentativas() {
        var desafio = novo();
        desafio.registrarTentativaErrada();
        desafio.registrarTentativaErrada();
        var depois = AGORA.plusMinutes(11);

        desafio.renovar("outro-hash", depois, VALIDADE);

        assertEquals("outro-hash", desafio.getCodigoHash());
        assertEquals(depois.plus(VALIDADE), desafio.getExpiraEm());
        assertEquals(depois, desafio.getUltimoEnvioEm());
        assertEquals(2, desafio.getTentativas());
        assertFalse(desafio.expirado(depois));
        assertFalse(desafio.podeReenviar(depois, Duration.ofSeconds(60)));
    }

    @Test
    void deveComecarSemTentativasNemExpirado() {
        var desafio = novo();

        assertEquals(0, desafio.getTentativas());
        assertFalse(desafio.esgotado(5));
        assertEquals(AGORA.plus(VALIDADE), desafio.getExpiraEm());
    }
}
