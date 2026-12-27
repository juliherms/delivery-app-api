package br.com.juliherms.shared;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class DocumentosTest {

    @Test
    void deveAceitarCpfValidoComOuSemMascara() {
        assertTrue(Documentos.cpfValido("529.982.247-25"));
        assertTrue(Documentos.cpfValido("52998224725"));
    }

    @Test
    void deveRejeitarCpfComDigitoVerificadorErrado() {
        assertFalse(Documentos.cpfValido("529.982.247-24"));
    }

    @Test
    void deveRejeitarCpfComDigitosRepetidos() {
        assertFalse(Documentos.cpfValido("111.111.111-11"));
    }

    @Test
    void deveRejeitarCpfComTamanhoErradoOuNulo() {
        assertFalse(Documentos.cpfValido("1234567"));
        assertFalse(Documentos.cpfValido(null));
    }

    @Test
    void deveAceitarCnpjValido() {
        assertTrue(Documentos.cnpjValido("11.222.333/0001-81"));
        assertTrue(Documentos.cnpjValido("11222333000181"));
    }

    @Test
    void deveRejeitarCnpjComDigitoVerificadorErradoOuRepetido() {
        assertFalse(Documentos.cnpjValido("11.222.333/0001-82"));
        assertFalse(Documentos.cnpjValido("00.000.000/0000-00"));
        assertFalse(Documentos.cnpjValido(null));
    }

    @Test
    void deveAceitarCnpjAlfanumericoComOuSemMascaraEmQualquerCaixa() {
        assertTrue(Documentos.cnpjValido("12.ABC.345/01DE-35"));
        assertTrue(Documentos.cnpjValido("ab12cd34ef5602"));
        assertTrue(Documentos.cnpjValido("  12ABC34501DE35  "));
    }

    @Test
    void deveRejeitarCnpjAlfanumericoComDigitoVerificadorErradoOuComLetra() {
        assertFalse(Documentos.cnpjValido("12ABC34501DE36"));
        assertFalse(Documentos.cnpjValido("12ABC34501DEA5"));
    }

    @Test
    void deveRejeitarCnpjComCaracteresIndevidosEmVezDeDescartaLos() {
        assertFalse(Documentos.cnpjValido("11.222.333/0001-81abc"));
        assertFalse(Documentos.cnpjValido("12 ABC 345 01DE 35"));
        assertFalse(Documentos.cnpjValido("11.222.333/0001-81\t"));
        assertFalse(Documentos.cnpjValido("12ÁBC34501DE35"));
    }

    /** O "s longo" (U+017F) vira "S" na conversão para maiúsculas; a validação precisa vir antes dela. */
    @Test
    void deveRejeitarCaractereQueSoViraLetraAsciiEmMaiusculas() {
        assertNull(Documentos.normalizarCnpj("\u017F2ABC34501DE35"));
        assertNull(Documentos.normalizarCnpj("\u0131"));
    }

    /** O cadastro é público e o campo não tem limite de tamanho: a conferência precisa ser linear. */
    @Test
    void deveRejeitarEntradaLongaSemDemorar() {
        String longa = " ".repeat(200_000) + "!";
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> assertNull(Documentos.normalizarCnpj(longa)));
    }

    @Test
    void deveNormalizarCnpjParaMaiusculasSemMascara() {
        assertEquals("12ABC34501DE35", Documentos.normalizarCnpj(" 12.abc.345/01de-35 "));
    }

    @Test
    void deveRemoverMascaraDoDocumento() {
        assertEquals("52998224725", Documentos.somenteDigitos("529.982.247-25"));
    }

    @Test
    void deveMascararCpfParaLog() {
        assertEquals("***.982.247-**", Documentos.mascararCpf("529.982.247-25"));
    }
}
