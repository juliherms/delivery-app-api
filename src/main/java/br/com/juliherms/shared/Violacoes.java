package br.com.juliherms.shared;

import java.sql.SQLException;

public final class Violacoes {

    /** SQLState do PostgreSQL para unique_violation. */
    private static final String UNIQUE_VIOLATION = "23505";

    private Violacoes() {
    }

    /** True se a causa for um conflito de lock otimista (@Version): outra transação alterou o mesmo registro. */
    public static boolean ehConcorrencia(Throwable erro) {
        for (Throwable t = erro; t != null; t = t.getCause()) {
            if (t instanceof jakarta.persistence.OptimisticLockException || t instanceof org.hibernate.StaleStateException) {
                return true;
            }
        }
        return false;
    }

    /** True somente se a causa for uma violação de UNIQUE; qualquer outra falha deve seguir como erro real. */
    public static boolean ehUnicidade(Throwable erro) {
        for (Throwable t = erro; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql && UNIQUE_VIOLATION.equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }
}
