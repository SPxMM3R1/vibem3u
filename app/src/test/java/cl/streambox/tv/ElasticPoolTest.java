package cl.streambox.tv;

import static org.junit.Assert.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import org.junit.Test;

/** Un hilo colgado no debe dejar en cola la resolución siguiente (issue #107). */
public final class ElasticPoolTest {
    @Test
    public void blockedThreadsDoNotStarveTheNextTask() throws Exception {
        ExecutorService pool = MainState.elasticPool("test-elastic", 2, 6);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch blocked = new CountDownLatch(2);
        try {
            for (int i = 0; i < 2; i++) {
                pool.execute(() -> {
                    blocked.countDown();
                    try {
                        release.await();
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                });
            }
            assertTrue("las dos tareas no se bloquearon", blocked.await(2, TimeUnit.SECONDS));

            CountDownLatch ran = new CountDownLatch(1);
            long startNs = System.nanoTime();
            pool.execute(ran::countDown);
            assertTrue("la tercera tarea no corrió", ran.await(1, TimeUnit.SECONDS));
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs);
            assertTrue("la tercera tarea tardó " + elapsedMs + " ms", elapsedMs < 1_000L);
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    public void fallbackThreadsAreCappedAndRecoverAfterRelease() throws Exception {
        ExecutorService pool = MainState.elasticPool("test-elastic-cap", 2, 6);
        int capacity = 6 + MainState.MAX_ELASTIC_FALLBACK_THREADS;
        CountDownLatch[] gates = new CountDownLatch[capacity];
        CountDownLatch blocked = new CountDownLatch(capacity);
        for (int index = 0; index < capacity; index++) {
            CountDownLatch gate = new CountDownLatch(1);
            gates[index] = gate;
            pool.execute(() -> {
                blocked.countDown();
                try {
                    gate.await();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            });
        }
        try {
            assertTrue("los " + capacity + " hilos no se bloquearon",
                    blocked.await(5, TimeUnit.SECONDS));

            boolean rejected = false;
            try {
                pool.execute(() -> { });
            } catch (RejectedExecutionException expected) {
                rejected = true;
            }
            assertTrue("la tarea siguiente no se rechazó", rejected);

            gates[capacity - 1].countDown();

            boolean accepted = false;
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while (System.nanoTime() < deadline) {
                try {
                    pool.execute(() -> { });
                    accepted = true;
                    break;
                } catch (RejectedExecutionException expected) {
                    Thread.sleep(20L);
                }
            }
            assertTrue("al liberar un hilo no se volvió a aceptar", accepted);
        } finally {
            for (CountDownLatch gate : gates) gate.countDown();
            pool.shutdownNow();
        }
    }
}
