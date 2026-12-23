package com.wanxiang.engine.service;

import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class WanxiangTaskExecutorTest {

    @Test
    void runsTasksOnDaemonWorkersAndShutsDown() throws Exception {
        WanxiangTaskExecutor executor = new WanxiangTaskExecutor(1, 2, 4);
        try {
            boolean daemon = executor.executor().submit(() -> Thread.currentThread().isDaemon()).get(2, TimeUnit.SECONDS);
            assertTrue(daemon, "共享工作线程应为 daemon，避免阻止 JVM 退出");
        } finally {
            executor.shutdown();
        }
        assertTrue(executor.executor().isShutdown());
    }
}
