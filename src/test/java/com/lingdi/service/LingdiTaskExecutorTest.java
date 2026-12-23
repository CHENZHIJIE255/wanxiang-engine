package com.lingdi.service;

import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class LingdiTaskExecutorTest {

    @Test
    void runsTasksOnDaemonWorkersAndShutsDown() throws Exception {
        LingdiTaskExecutor executor = new LingdiTaskExecutor(1, 2, 4);
        try {
            boolean daemon = executor.executor().submit(() -> Thread.currentThread().isDaemon()).get(2, TimeUnit.SECONDS);
            assertTrue(daemon, "共享工作线程应为 daemon，避免阻止 JVM 退出");
        } finally {
            executor.shutdown();
        }
        assertTrue(executor.executor().isShutdown());
    }
}
