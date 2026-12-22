package br.com.juliherms.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.juliherms.auth.application.CodigoAcesso;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Geração, hash e conferência do código de acesso, sem Quarkus. */
class CodigoAcessoTest {

    private static final String SEGREDO = "segredo-de-teste";
    /** HMAC-SHA256("123456") com o segredo acima, calculado fora do Java (Python hmac). */
    private static final String HASH_CONHECIDO = "f0132703e2f13554dbda837eb840cf25a82d69e16bbae2c3dc44f1ee0b3ca9f0";

    private final CodigoAcesso codigos = new CodigoAcesso(SEGREDO);

    @Test
    void deveGerarSempreSeisDigitosNumericos() {
        for (int i = 0; i < 2_000; i++) {
            assertTrue(codigos.gerar().matches("\\d{6}"));
        }
    }

    @Test
    void deveGerarCodigosDiferentesEntreChamadas() {
        var distintos = new java.util.HashSet<String>();
        for (int i = 0; i < 200; i++) {
            distintos.add(codigos.gerar());
        }
        assertTrue(distintos.size() > 150, "gerou poucos códigos distintos: " + distintos.size());
    }

    @Test
    void deveCalcularHmacSha256ComOSegredoDeConfiguracao() {
        assertEquals(HASH_CONHECIDO, codigos.hash("123456"));
    }

    @Test
    void deveGuardarHashQueNaoContemOCodigoEMudaComOSegredo() {
        String hash = codigos.hash("123456");

        assertEquals(64, hash.length());
        assertTrue(hash.matches("[0-9a-f]{64}"));
        assertNotEquals("123456", hash);
        assertFalse(hash.contains("123456"));
        assertNotEquals(hash, new CodigoAcesso("outro-segredo").hash("123456"));
    }

    @Test
    void deveConferirSoOCodigoCertoContraOHashGuardado() {
        String hash = codigos.hash("123456");

        assertTrue(codigos.confere("123456", hash));
        assertFalse(codigos.confere("123457", hash));
        assertFalse(codigos.confere("12345", hash));
        assertFalse(codigos.confere("1234567", hash));
        assertFalse(codigos.confere("", hash));
    }

    @Test
    void deveRecusarHashDeOutroTamanhoOuDeOutroSegredo() {
        String hash = codigos.hash("123456");

        assertFalse(codigos.confere("123456", hash.substring(0, 63)));
        assertFalse(codigos.confere("123456", hash + "0"));
        assertFalse(codigos.confere("123456", new CodigoAcesso("outro-segredo").hash("123456")));
    }

    /**
     * Alarme de regressão, não prova: o tempo de execução não é mensurável de forma estável em teste. Se alguém trocar
     * a comparação por {@code equals}, que sai no primeiro byte diferente, este teste avisa.
     */
    @Test
    void deveCompararOHashComMessageDigestIsEqualENaoComEquals() throws Exception {
        String fonte = Files.readString(Path.of("src/main/java/br/com/juliherms/auth/application/CodigoAcesso.java"));

        assertTrue(fonte.contains("MessageDigest.isEqual("));
        assertFalse(fonte.contains(".equals("));
        assertFalse(fonte.contains(".equalsIgnoreCase("));
        assertFalse(fonte.contains(".contentEquals("));
        assertFalse(fonte.contains("Objects.equals("));
    }
}
