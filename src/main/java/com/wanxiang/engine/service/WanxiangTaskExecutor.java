package com.wanxiang.engine.service;

import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 全局共享的有界后台线程池：角色 Agent、记忆预取、双审校等并发任务统一使用。
 * 有界队列 + CallerRunsPolicy 防止无限堆积；daemon 线程不阻止 JVM 退出；Spring 容器统一关闭。
 */
@Component
public class WanxiangTaskExecutor {

    private final ThreadPoolExecutor executor;

    public WanxiangTaskExecutor(
            @Value("${wanxiang.executor.core-size:4}") int coreSize,
            @Value("${wanxiang.executor.max-size:8}") int maxSize,
            @Value("${wanxiang.executor.queue-capacity:64}") int queueCapacity) {
        int core = Math.max(1, coreSize);
        int max = Math.max(core, maxSize);
        int capacity = Math.max(1, queueCapacity);
        AtomicInteger seq = new AtomicInteger();
        ThreadFactory factory = r -> {
            Thread t = new Thread(r, "wanxiang-worker-" + seq.incrementAndGet());
            t.setDaemon(true);
            return t;
        };
        this.executor = new ThreadPoolExecutor(core, max, 60L, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(capacity), factory, new ThreadPoolExecutor.CallerRunsPolicy());
        this.executor.allowCoreThreadTimeOut(true);
    }

    public ExecutorService executor() {
        return executor;
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }
}
