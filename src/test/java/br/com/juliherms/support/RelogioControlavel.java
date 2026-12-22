package br.com.juliherms.support;

import jakarta.annotation.Priority;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Singleton;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Relógio dos testes: segue o relógio real, mais um deslocamento que o teste avança à vontade.
 * Substitui o {@code Clock} de produção; cada teste que o mexe deve chamar {@link #restaurar()}.
 */
@Alternative
@Priority(1)
@Singleton
public class RelogioControlavel extends Clock {

    /** Quanto o ponto de encontro espera pelos demais; só estoura se alguém ficar preso (ex.: esperando um lock). */
    private static final long ESPERA_DO_ENCONTRO_MS = 300;

    private volatile Duration deslocamento = Duration.ZERO;
    private volatile CountDownLatch encontro;
    private final Set<Thread> jaChegaram = ConcurrentHashMap.newKeySet();

    public void avancar(Duration tempo) {
        deslocamento = deslocamento.plus(tempo);
    }

    /**
     * Arma um ponto de encontro: a primeira consulta de cada thread ao relógio espera até que {@code participantes}
     * threads tenham chegado. Serve para provar corridas sem {@code sleep}: o serviço consulta o relógio depois de
     * ler o desafio e antes de gravar, então as threads só seguem quando todas já leram o estado antigo.
     * Se alguma thread estiver bloqueada (por um lock, por exemplo), a espera estoura e as demais seguem.
     */
    public void exigirEncontro(int participantes) {
        jaChegaram.clear();
        encontro = new CountDownLatch(participantes);
    }

    public void restaurar() {
        deslocamento = Duration.ZERO;
        encontro = null;
        jaChegaram.clear();
    }

    @Override
    public ZoneId getZone() {
        return ZoneId.systemDefault();
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }

    @Override
    public Instant instant() {
        var ponto = encontro;
        if (ponto != null && jaChegaram.add(Thread.currentThread())) {
            ponto.countDown();
            try {
                ponto.await(ESPERA_DO_ENCONTRO_MS, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        return Instant.now().plus(deslocamento);
    }
}
