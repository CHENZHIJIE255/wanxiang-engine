package com.wanxiang.engine.editor.agent;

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
 * 编辑器 Agent 专用执行器：agent 单线程串行队列 + 网页读取有界线程池。
 * 由 Spring 统一管理生命周期；避免静态线程池或每个实例各自创建线程池导致测试/热部署泄漏。
 */
@Component
public class EditorTaskExecutors {

    private final ThreadPoolExecutor agentExecutor;
    private final ThreadPoolExecutor webReaderExecutor;

    public EditorTaskExecutors(
            @Value("${wanxiang.editor.agent.queue-capacity:64}") int agentQueueCapacity,
            @Value("${wanxiang.editor.web-reader.max-threads:4}") int webReaderThreads,
            @Value("${wanxiang.editor.web-reader.queue-capacity:32}") int webReaderQueueCapacity) {
        this.agentExecutor = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(Math.max(1, agentQueueCapacity)),
                daemonFactory("editor-agent"), new ThreadPoolExecutor.CallerRunsPolicy());
        int threads = Math.max(1, webReaderThreads);
        this.webReaderExecutor = new ThreadPoolExecutor(threads, threads, 60L, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(Math.max(1, webReaderQueueCapacity)),
                daemonFactory("editor-web-reader"), new ThreadPoolExecutor.CallerRunsPolicy());
        this.webReaderExecutor.allowCoreThreadTimeOut(true);
    }

    private static ThreadFactory daemonFactory(String prefix) {
        AtomicInteger seq = new AtomicInteger();
        return r -> {
            Thread t = new Thread(r, prefix + "-" + seq.incrementAndGet());
            t.setDaemon(true);
            return t;
        };
    }

    public ExecutorService agentExecutor() {
        return agentExecutor;
    }

    public ExecutorService webReaderExecutor() {
        return webReaderExecutor;
    }

    @PreDestroy
    public void shutdown() {
        agentExecutor.shutdownNow();
        webReaderExecutor.shutdownNow();
    }
}
