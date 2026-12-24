package com.wanxiang.engine.adapter.coordination;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SpringApplicationCoordinatorTest {

    @Test
    void transactionMethodsDelegateToTransactionTemplate() {
        PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
        TransactionStatus status = mock(TransactionStatus.class);
        when(tx.getTransaction(any())).thenReturn(status);
        SpringApplicationCoordinator coordinator = new SpringApplicationCoordinator(tx);

        assertEquals("ok", coordinator.inTransaction(() -> "ok"));
        verify(tx).commit(status);

        AtomicInteger calls = new AtomicInteger();
        coordinator.runInTransaction(calls::incrementAndGet);
        assertEquals(1, calls.get());
        verify(tx, times(2)).getTransaction(any());
    }

    @Test
    void turnLockSerializesConcurrentActionsAndReleasesOnFailure() throws Exception {
        PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
        SpringApplicationCoordinator coordinator = new SpringApplicationCoordinator(tx);
        AtomicInteger active = new AtomicInteger();
        AtomicInteger maxActive = new AtomicInteger();
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            Runnable task = () -> {
                try {
                    ready.countDown();
                    go.await(5, TimeUnit.SECONDS);
                    coordinator.withTurnLock(() -> {
                        int now = active.incrementAndGet();
                        maxActive.accumulateAndGet(now, Math::max);
                        Thread.sleep(60);
                        active.decrementAndGet();
                        return null;
                    });
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            };
            var f1 = pool.submit(task);
            var f2 = pool.submit(task);
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            go.countDown();
            f1.get(5, TimeUnit.SECONDS);
            f2.get(5, TimeUnit.SECONDS);
            assertEquals(1, maxActive.get(), "turn lock must serialize concurrent actions");
            assertThrows(IllegalStateException.class, () -> coordinator.withTurnLock(() -> {
                throw new IllegalStateException("boom");
            }));
            // lock released after failure: next action must succeed
            assertEquals(7, coordinator.withTurnLock(() -> 7));
        } finally {
            pool.shutdownNow();
        }
    }
}
