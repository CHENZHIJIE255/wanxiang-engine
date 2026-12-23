package com.wanxiang.engine.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.ai.LlmService;
import com.wanxiang.engine.ai.MockLlmService;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 测试用 LLM：优先返回 enqueue 的脚本响应，队列空则退回离线 Mock。
 * 并行角色 Agent 调用时，若脚本响应带 "actor":"id" 且当前 user prompt 的【你是谁】包含同一角色 id，
 * 会优先匹配对应响应，避免多线程轮询同一队列导致的响应错配（测试稳定性，不影响生产代码）。
 */
public class ScriptedLlm implements LlmService {

    private final MockLlmService fallback;
    private final Deque<String> queue = new ArrayDeque<>();
    private final Object queueLock = new Object();
    private final List<String> prompts = Collections.synchronizedList(new ArrayList<>());
    private final List<Boolean> transactionFlags = Collections.synchronizedList(new ArrayList<>());
    private final AtomicInteger calls = new AtomicInteger();
    private volatile long delayMs = 0;

    public ScriptedLlm(ObjectMapper om) {
        this.fallback = new MockLlmService(om);
    }

    public void reset() {
        synchronized (queueLock) {
            queue.clear();
        }
        prompts.clear();
        transactionFlags.clear();
        calls.set(0);
        delayMs = 0;
    }

    public void enqueue(String... responses) {
        synchronized (queueLock) {
            for (String r : responses) queue.add(r);
        }
    }

    public void setDelayMs(long ms) {
        this.delayMs = ms;
    }

    public int calls() {
        return calls.get();
    }

    public List<String> prompts() {
        synchronized (prompts) {
            return new ArrayList<>(prompts);
        }
    }

    public List<Boolean> transactionFlags() {
        synchronized (transactionFlags) {
            return new ArrayList<>(transactionFlags);
        }
    }

    @Override
    public String chat(String systemPrompt, String userPrompt) {
        calls.incrementAndGet();
        transactionFlags.add(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive());
        prompts.add((systemPrompt == null ? "" : systemPrompt) + "\n---USER---\n" + (userPrompt == null ? "" : userPrompt));
        if (delayMs > 0) {
            try { Thread.sleep(delayMs); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
        String scripted = pollForPrompt(userPrompt);
        return scripted != null ? scripted : fallback.chat(systemPrompt, userPrompt);
    }

    private String pollForPrompt(String userPrompt) {
        synchronized (queueLock) {
            if (queue.isEmpty()) return null;
            String promptActor = extractPromptActor(userPrompt);
            if (promptActor != null) {
                for (Iterator<String> it = queue.iterator(); it.hasNext(); ) {
                    String r = it.next();
                    if (promptActor.equals(extractResponseActor(r))) {
                        it.remove();
                        return r;
                    }
                }
            }
            return queue.poll();
        }
    }

    private static String extractPromptActor(String userPrompt) {
        if (userPrompt == null) return null;
        int who = userPrompt.indexOf("【你是谁】");
        if (who < 0) return null;
        int l = userPrompt.indexOf('（', who);
        int r = l < 0 ? -1 : userPrompt.indexOf('）', l + 1);
        if (l < 0 || r <= l) return null;
        String id = userPrompt.substring(l + 1, r).trim();
        return id.isBlank() ? null : id;
    }

    private static String extractResponseActor(String raw) {
        if (raw == null) return null;
        int i = raw.indexOf("\"actor\"");
        if (i < 0) return null;
        int colon = raw.indexOf(':', i);
        if (colon < 0) return null;
        int q1 = raw.indexOf('"', colon + 1);
        int q2 = q1 < 0 ? -1 : raw.indexOf('"', q1 + 1);
        if (q1 < 0 || q2 <= q1) return null;
        String v = raw.substring(q1 + 1, q2).trim();
        return v.isBlank() ? null : v;
    }
}
