package br.com.juliherms.shared;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
    void deveRemoverMascaraDoDocumento() {
        assertEquals("52998224725", Documentos.somenteDigitos("529.982.247-25"));
    }

    @Test
    void deveMascararCpfParaLog() {
        assertEquals("***.982.247-**", Documentos.mascararCpf("529.982.247-25"));
    }
}
