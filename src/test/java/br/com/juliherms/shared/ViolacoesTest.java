package br.com.juliherms.shared;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.juliherms.auth.api.LoginRequest;
import br.com.juliherms.cliente.api.CadastrarClienteRequest;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;

class ViolacoesTest {

    @Test
    void deveReconhecerViolacaoDeUnicidadeMesmoComoCausaAninhada() {
        var causa = new SQLException("duplicate key", "23505");
        assertTrue(Violacoes.ehUnicidade(new RuntimeException("persist", new RuntimeException(causa))));
    }

    @Test
    void naoDeveTratarOutrosErrosDeBancoComoUnicidade() {
        assertFalse(Violacoes.ehUnicidade(new RuntimeException(new SQLException("falha de conexao", "08006"))));
        assertFalse(Violacoes.ehUnicidade(new SQLException("check violada", "23514")));
        assertFalse(Violacoes.ehUnicidade(new RuntimeException("sem causa SQL")));
    }

    @Test
    void naoDeveExporASenhaNoToStringDosRequests() {
        assertEquals("LoginRequest[senha=***]", new LoginRequest("a@b.com", "segredo123").toString());
        var cadastro = new CadastrarClienteRequest("Ana", "a@b.com", "segredo123", "52998224725", "1", null);
        assertFalse(cadastro.toString().contains("segredo123"));
    }
}
