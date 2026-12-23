package com.wanxiang.engine.editor;

import com.wanxiang.engine.editor.agent.EditorTaskExecutors;

import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class EditorTaskExecutorsTest {

    @Test
    void usesManagedDaemonExecutorsAndShutsDown() throws Exception {
        EditorTaskExecutors executors = new EditorTaskExecutors(4, 2, 4);
        try {
            assertTrue(executors.agentExecutor().submit(() -> Thread.currentThread().isDaemon()).get(2, TimeUnit.SECONDS));
            assertTrue(executors.webReaderExecutor().submit(() -> Thread.currentThread().isDaemon()).get(2, TimeUnit.SECONDS));
        } finally {
            executors.shutdown();
        }
        assertTrue(executors.agentExecutor().isShutdown());
        assertTrue(executors.webReaderExecutor().isShutdown());
    }
}
