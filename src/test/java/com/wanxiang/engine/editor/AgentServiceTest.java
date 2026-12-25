package com.wanxiang.engine.editor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.ai.LlmMessage;
import com.wanxiang.engine.ai.LlmResult;
import com.wanxiang.engine.ai.LlmRuntimeConfig;
import com.wanxiang.engine.ai.LlmService;
import com.wanxiang.engine.ai.LlmToolCall;
import com.wanxiang.engine.ai.LlmToolChatResult;
import com.wanxiang.engine.editor.agent.AgentEventHub;
import com.wanxiang.engine.editor.agent.AgentService;
import com.wanxiang.engine.editor.agent.EditorAgentRunner;
import com.wanxiang.engine.editor.agent.EditorSessionService;
import com.wanxiang.engine.editor.agent.EditorTaskExecutors;
import com.wanxiang.engine.editor.draft.DraftMentionService;
import com.wanxiang.engine.editor.draft.DraftService;
import com.wanxiang.engine.editor.tools.EditorToolDispatcher;
import com.wanxiang.engine.editor.tools.EditorWebSearchService;
import com.wanxiang.engine.service.LocalLogService;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import dev.langchain4j.agent.tool.ToolSpecification;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

class AgentServiceTest {

    private final ObjectMapper om = new ObjectMapper();
    private ScenarioRuntimePaths paths;
    private DraftService draftService;
    private DraftMentionService mentionService;
    private FakeLlm llm;
    private AgentService agent;
    private EditorAgentRunner runner;
    private EditorSessionService sessionService;
    private EditorTaskExecutors executors;
    private EditorToolDispatcher toolDispatcher;
    private LocalLogService logs;
    private AgentEventHub hub;
    private Path tempDir;
    private String draftId;

    @BeforeEach
    void setUp(@TempDir Path dir) throws Exception {
        tempDir = dir;
        paths = new ScenarioRuntimePaths(dir.resolve("scenarios").toString(), dir.resolve("runtime").toString());
        logs = new LocalLogService(om, new com.wanxiang.engine.service.store.LocalFileStore());
        ReflectionTestUtils.setField(logs, "logsDir", dir.resolve("logs").toString());
        draftService = new DraftService(paths, om, logs);
        mentionService = new DraftMentionService(draftService, om);
        llm = new FakeLlm();
        hub = new AgentEventHub(om);
        executors = new EditorTaskExecutors(64, 2, 8);
        EditorWebSearchService webSearchService = new EditorWebSearchService(om);
        toolDispatcher = new EditorToolDispatcher(draftService, om, webSearchService);
        agent = newTestAgent(llm, false);
        draftId = String.valueOf(draftService.createDraft(Map.of("mode", "blank", "name", "Agent Draft", "language", "en")).get("draftId"));
    }

    @AfterEach
    void tearDown() {
        if (executors != null) executors.shutdown();
    }

    private AgentService newTestAgent(LlmService llmService, boolean webSearchEnabled) {
        LlmRuntimeConfig runtimeConfig = new LlmRuntimeConfig(
                om, tempDir.resolve("no-settings.json").toString(), true,
                "https://example.invalid/v1", "", "mock", 60, true, "high", 0.7, 16384,
                webSearchEnabled, "https://example.invalid/?q={query}");
        EditorAgentRunner r = new EditorAgentRunner(draftService, mentionService, llmService, logs, om,
                executors, toolDispatcher, runtimeConfig);
        ReflectionTestUtils.setField(r, "maxSteps", 12);
        ReflectionTestUtils.setField(r, "maxPromptChars", 60000);
        EditorSessionService ss = new EditorSessionService(draftService, mentionService, hub, paths, om, r);
        if (llmService == llm) {
            runner = r;
            sessionService = ss;
        }
        return new AgentService(ss);
    }

    private static final class FakeLlm implements LlmService {
        private final Deque<Object> queue = new ArrayDeque<>();
        final List<String> systemPrompts = new ArrayList<>();
        final List<String> userPrompts = new ArrayList<>();
        volatile long delayMs = 0;

        synchronized void enqueue(Object... items) {
            for (Object item : items) queue.add(item);
        }

        @Override
        public String chat(String systemPrompt, String userPrompt) {
            return chatDetailed(systemPrompt, userPrompt).content();
        }

        @Override
        public synchronized LlmResult chatDetailed(String systemPrompt, String userPrompt) {
            systemPrompts.add(systemPrompt == null ? "" : systemPrompt);
            userPrompts.add(userPrompt == null ? "" : userPrompt);
            if (delayMs > 0) {
                try { Thread.sleep(delayMs); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException("interrupted"); }
            }
            Object next = queue.isEmpty() ? "{\"type\":\"final\",\"message\":\"fallback done\"}" : queue.poll();
            if (next instanceof Throwable t) throw new IllegalStateException(t.getMessage());
            return new LlmResult(String.valueOf(next), 100, 20);
        }
    }

    private static final class FakeNativeLlm implements LlmService {
        private final Deque<Object> nativeQueue = new ArrayDeque<>();
        private final Deque<String> fallbackQueue = new ArrayDeque<>();
        final List<List<LlmMessage>> histories = new ArrayList<>();
        final List<List<ToolSpecification>> toolSpecs = new ArrayList<>();
        final List<String> systemPrompts = new ArrayList<>();
        boolean failNative = false;

        synchronized void enqueueNative(Object... items) {
            for (Object item : items) nativeQueue.add(item);
        }

        synchronized void enqueueFallback(String... items) {
            for (String item : items) fallbackQueue.add(item);
        }

        @Override
        public boolean supportsNativeTools() {
            return true;
        }

        @Override
        public String chat(String systemPrompt, String userPrompt) {
            return chatDetailed(systemPrompt, userPrompt).content();
        }

        @Override
        public synchronized LlmResult chatDetailed(String systemPrompt, String userPrompt) {
            String next = fallbackQueue.isEmpty()
                    ? "{\"type\":\"final\",\"message\":\"fallback\"}" : fallbackQueue.poll();
            return new LlmResult(next, 10, 5);
        }

        @Override
        public synchronized LlmToolChatResult chatWithTools(String systemPrompt, List<LlmMessage> messages,
                                                            List<ToolSpecification> tools, String purpose) {
            systemPrompts.add(systemPrompt);
            histories.add(new ArrayList<>(messages));
            toolSpecs.add(new ArrayList<>(tools));
            if (failNative) throw new IllegalStateException("provider does not support tools");
            Object next = nativeQueue.poll();
            if (next instanceof Throwable t) throw new IllegalStateException(t.getMessage());
            if (next == null) return new LlmToolChatResult("fallback final", List.of(), 1, 1);
            return (LlmToolChatResult) next;
        }
    }

    private Map<String, Object> waitSession(String sessionId, Predicate<Map<String, Object>> condition) throws Exception {
        return waitSession(agent, draftId, sessionId, condition);
    }

    private Map<String, Object> waitSession(AgentService service, String sessionId,
                                            Predicate<Map<String, Object>> condition) throws Exception {
        return waitSession(service, draftId, sessionId, condition);
    }

    private Map<String, Object> waitSession(AgentService service, String sessionDraftId, String sessionId,
                                            Predicate<Map<String, Object>> condition) throws Exception {
        long deadline = System.currentTimeMillis() + 6000;
        Map<String, Object> last = null;
        while (System.currentTimeMillis() < deadline) {
            last = service.getSession(sessionDraftId, sessionId);
            if (condition.test(last)) return last;
            Thread.sleep(25);
        }
        fail("Timed out waiting for session state; last status=" + (last == null ? null : last.get("status"))
                + " messages=" + (last == null ? null : last.get("messages")));
        return last;
    }

    @Test
    @SuppressWarnings("unchecked")
    void toolLoopUpdatesPlanWritesPatchesValidatesAndTracksUsage() throws Exception {
        llm.enqueue(
                "{\"type\":\"tool\",\"tool\":\"update_plan\",\"args\":{\"plan\":[{\"title\":\"Outline\",\"status\":\"done\"},{\"title\":\"Refine world docs\",\"status\":\"in_progress\"}]},\"thought\":\"plan the work\"}",
                "{\"type\":\"tool\",\"tool\":\"write_file\",\"args\":{\"file\":\"world/overview.md\",\"content\":\"# Core World\\n\\nOld line.\\n\"},\"thought\":\"write core pass\"}",
                "{\"type\":\"tool\",\"tool\":\"patch_file\",\"args\":{\"file\":\"world/overview.md\",\"oldText\":\"Old line.\",\"newText\":\"Refined line.\"},\"thought\":\"second pass\"}",
                "{\"type\":\"tool\",\"tool\":\"validate_scenario\",\"args\":{},\"thought\":\"check\"}",
                "{\"type\":\"final\",\"message\":\"World docs refined and validated.\"}");
        Map<String, Object> created = agent.createSession(draftId, "");
        String sid = String.valueOf(created.get("id"));
        agent.sendMessage(draftId, sid, "Please build the world docs");
        Map<String, Object> done = waitSession(sid, s -> "idle".equals(s.get("status")));

        List<Map<String, Object>> messages = (List<Map<String, Object>>) done.get("messages");
        assertEquals(1 + 4 * 2 + 1, messages.size());
        assertEquals("user", messages.get(0).get("role"));
        assertEquals("assistant", messages.get(messages.size() - 1).get("role"));
        assertEquals("final", messages.get(messages.size() - 1).get("kind"));
        assertTrue(String.valueOf(messages.get(messages.size() - 1).get("content")).contains("validated"));
        assertEquals(0, ((Number) messages.get(messages.size() - 1).get("diffFrom")).intValue());
        assertEquals(2, ((Number) messages.get(messages.size() - 1).get("diffTo")).intValue());
        Map<String, Object> rangeDiff = draftService.revisionRangeDiff(draftId, 0, 2);
        List<Map<String, Object>> rangeChanges = (List<Map<String, Object>>) rangeDiff.get("changes");
        assertEquals(1, rangeChanges.size());
        assertEquals("world/overview.md", rangeChanges.get(0).get("path"));
        assertEquals("modified", rangeChanges.get(0).get("status"));

        List<Map<String, Object>> plan = (List<Map<String, Object>>) done.get("plan");
        assertEquals(2, plan.size());
        assertEquals("done", plan.get(0).get("status"));
        assertEquals("in_progress", plan.get(1).get("status"));

        assertEquals("# Core World\n\nRefined line.\n", draftService.readFile(draftId, "world/overview.md").get("content"));
        assertEquals(2, draftService.readMeta(draftId).getRevision());
        assertEquals(3, ((List<?>) draftService.listRevisions(draftId).get("revisions")).size());

        Map<String, Object> usage = (Map<String, Object>) done.get("usage");
        assertEquals(5, ((Number) usage.get("requests")).intValue());
        assertEquals(500, ((Number) usage.get("promptTokens")).intValue());
        assertEquals(100, ((Number) usage.get("completionTokens")).intValue());
        assertEquals(600, ((Number) usage.get("totalTokens")).intValue());

        assertTrue(llm.systemPrompts.get(0).contains("WANXIANG_EDITOR_AGENT"));
        assertTrue(llm.systemPrompts.get(0).contains("English (en)"));
        String system = llm.systemPrompts.get(0);
        assertTrue(system.contains("STAGE GATES"));
        assertTrue(system.contains("write_files"));
        assertTrue(system.contains("data.secrets never empty"));
        assertTrue(system.contains("engine_doc"));
        assertTrue(system.contains("describe_field"));
        // 常驻提示词保留因果与硬规则，详细字段契约交给引擎百科按需查询
        for (String required : List.of("commonKnowledge", "reactions", "evidenceAll", "advanceAnyKeywords",
                "failOutcome", "relations.jsonl", "knownBy", "lockedUntil", "scheduled_events", "extra")) {
            assertTrue(system.contains(required), "system prompt missing core consequence: " + required);
        }
        com.wanxiang.engine.handbook.EngineHandbook handbook = com.wanxiang.engine.handbook.EngineHandbook.load();
        for (String id : List.of("fields.world.anchor.witnessedBy", "fields.world.anchor.minute",
                "fields.world.docs.items", "fields.template.data.worldview",
                "fields.scenario.promptExtras.facts")) {
            assertTrue(handbook.byId(id).isPresent(), "handbook missing schema entry: " + id);
        }
        assertTrue(llm.userPrompts.get(0).contains("world/overview.md") || llm.userPrompts.get(0).contains("[FILES]"));
        assertTrue(Files.exists(paths.draftDir(draftId).resolve(".agent/sessions/" + sid + ".json")));
    }

    @Test
    void chineseDraftUsesChineseEditorPrompt() throws Exception {
        String zhDraft = String.valueOf(draftService.createDraft(
                Map.of("mode", "blank", "name", "中文草稿", "language", "zh-CN")).get("draftId"));
        String sid = String.valueOf(agent.createSession(zhDraft, "中文测试").get("id"));
        llm.enqueue("{\"type\":\"final\",\"message\":\"好的。\"}");
        agent.sendMessage(zhDraft, sid, "开始");
        Map<String, Object> done = waitSession(agent, zhDraft, sid, s -> "idle".equals(s.get("status")));
        assertNotNull(done);
        String system = llm.systemPrompts.get(0);
        assertTrue(system.contains("WANXIANG_EDITOR_AGENT"));
        assertTrue(system.contains("阶段门禁"));
        assertTrue(system.contains("运行时后果"));
        assertTrue(system.contains("engine_doc"));
        assertTrue(system.contains("简体中文 (zh-CN)"));
        assertFalse(system.contains("STAGE GATES"), "zh draft should use zh editor prompt");
    }

    @Test
    @SuppressWarnings("unchecked")
    void askUserPausesTaskAndContinuesAfterReply() throws Exception {
        llm.enqueue(
                "{\"type\":\"tool\",\"tool\":\"ask_user\",\"args\":{\"question\":\"Which tone?\",\"options\":[\"Dark mystery\",\"Light adventure\"]}}");
        String sid = String.valueOf(agent.createSession(draftId, "Clarify").get("id"));
        agent.sendMessage(draftId, sid, "Make a scenario");
        Map<String, Object> waiting = waitSession(sid, s -> "waiting_user".equals(s.get("status")));
        List<Map<String, Object>> messages = (List<Map<String, Object>>) waiting.get("messages");
        Map<String, Object> askMsg = messages.get(messages.size() - 1);
        assertEquals("ask", askMsg.get("kind"));
        assertEquals("Which tone?", askMsg.get("content"));
        assertTrue(String.valueOf(askMsg.get("ask")).contains("Dark mystery"));

        llm.enqueue("{\"type\":\"final\",\"message\":\"Great, dark mystery it is.\"}");
        agent.sendMessage(draftId, sid, "Dark mystery");
        Map<String, Object> done = waitSession(sid, s -> "idle".equals(s.get("status")));
        List<Map<String, Object>> after = (List<Map<String, Object>>) done.get("messages");
        assertTrue(after.stream().anyMatch(m -> "user".equals(m.get("role")) && String.valueOf(m.get("content")).contains("Dark mystery")));
        assertTrue(after.stream().anyMatch(m -> "final".equals(m.get("kind"))));
        assertEquals(2, ((Number) ((Map<String, Object>) done.get("usage")).get("requests")).intValue());
    }

    @Test
    @SuppressWarnings("unchecked")
    void invalidResponsesAreRetriedAndModelErrorsCanBeRetried() throws Exception {
        String sid = String.valueOf(agent.createSession(draftId, "Retry").get("id"));
        // 纯文本会被当作 final；含 { 但缺少必填字段/无法解析会触发 invalid 重试，连续 3 次后进入 error
        llm.enqueue("{\"type\":\"tool\"", "{\"type\":\"tool\"", "{\"type\":\"tool\"");
        agent.sendMessage(draftId, sid, "Try invalid");
        Map<String, Object> failed = waitSession(sid, s -> "error".equals(s.get("status")));
        assertTrue(String.valueOf(failed.get("lastError")).contains("valid agent JSON"));

        // 等待上一次 run 的 finally 清理 activeRuns 后再重试
        Thread.sleep(120);
        llm.enqueue(new IllegalStateException("boom"));
        agent.retry(draftId, sid);
        Map<String, Object> errored = waitSession(sid, s -> "error".equals(s.get("status")) && String.valueOf(s.get("lastError")).contains("boom"));
        Thread.sleep(120);
        llm.enqueue("{\"type\":\"final\",\"message\":\"Recovered\"}");
        agent.retry(draftId, sid);
        Map<String, Object> recovered = waitSession(sid, s -> "idle".equals(s.get("status")));
        List<Map<String, Object>> messages = (List<Map<String, Object>>) recovered.get("messages");
        assertTrue(messages.stream().anyMatch(m -> "final".equals(m.get("kind")) && String.valueOf(m.get("content")).contains("Recovered")));
    }

    @Test
    @SuppressWarnings("unchecked")
    void mentionsArePersistedAndInjectedAsScopedContext() throws Exception {
        draftService.scaffold(draftId, Map.of("kind", "character", "id", "c_maria", "name", "Maria",
                "role", "Dockmaster", "control", "AI", "secrets", "She hides the cargo ledger."));
        llm.enqueue("{\"type\":\"final\",\"message\":\"Checked the characters.\"}");
        String sid = String.valueOf(agent.createSession(draftId, "Mentions").get("id"));
        List<Map<String, Object>> mentions = List.of(
                Map.of("type", "characters"),
                Map.of("type", "character", "id", "c_maria"));
        agent.sendMessage(draftId, sid, "请检查 @角色 和 @角色:Maria", mentions);
        Map<String, Object> done = waitSession(sid, s -> "idle".equals(s.get("status")));
        List<Map<String, Object>> messages = (List<Map<String, Object>>) done.get("messages");
        Map<String, Object> userMsg = messages.get(0);
        assertEquals(2, ((List<?>) userMsg.get("mentions")).size());
        String prompt = llm.userPrompts.get(llm.userPrompts.size() - 1);
        assertTrue(prompt.contains("[ATTACHED @MENTIONS — SCOPED CONTEXT]"));
        assertTrue(prompt.contains("@角色 (all characters)"));
        assertTrue(prompt.contains("@角色:c_maria"));
        assertTrue(prompt.contains("She hides the cargo ledger."));
    }

    @Test
    @SuppressWarnings("unchecked")
    void stageGateBlocksNextStageToolsUntilUserConfirms() throws Exception {
        llm.enqueue(
                "{\"type\":\"tool\",\"tool\":\"update_plan\",\"args\":{\"plan\":[{\"title\":\"Outline\",\"status\":\"in_progress\"},{\"title\":\"World skeleton\",\"status\":\"pending\"}]}}",
                "{\"type\":\"tool\",\"tool\":\"update_plan\",\"args\":{\"plan\":[{\"title\":\"Outline\",\"status\":\"done\"},{\"title\":\"World skeleton\",\"status\":\"in_progress\"}]}}",
                "{\"type\":\"tool\",\"tool\":\"write_file\",\"args\":{\"file\":\"world/should_not_exist.md\",\"content\":\"blocked\"}}",
                "{\"type\":\"final\",\"message\":\"Outline complete. Please confirm before world skeleton.\"}");
        String sid = String.valueOf(agent.createSession(draftId, "Stage Gate").get("id"));
        agent.sendMessage(draftId, sid, "Create a scenario stage by stage");
        Map<String, Object> done = waitSession(sid, s -> "idle".equals(s.get("status")));
        List<Map<String, Object>> plan = (List<Map<String, Object>>) done.get("plan");
        assertEquals("done", plan.get(0).get("status"));
        assertEquals("pending", plan.get(1).get("status"), "下一阶段必须保持 pending 等待用户确认");
        List<Map<String, Object>> messages = (List<Map<String, Object>>) done.get("messages");
        assertTrue(messages.stream().anyMatch(m -> "tool".equals(m.get("role"))
                && String.valueOf(m.get("content")).contains("BLOCKED_BY_STAGE_GATE")));
        assertTrue(messages.stream().anyMatch(m -> "final".equals(m.get("kind"))
                && String.valueOf(m.get("content")).contains("confirm")));
        assertFalse(draftService.listFiles(draftId).stream().anyMatch(f -> "world/should_not_exist.md".equals(f.get("path"))));
        assertTrue(llm.userPrompts.stream().anyMatch(p -> p.contains("STAGE GATE ACTIVE")));
    }

    @Test
    @SuppressWarnings("unchecked")
    void batchWriteFilesCreatesMultipleFilesInOneRevision() throws Exception {
        String response = "{\"type\":\"tool\",\"tool\":\"write_files\",\"args\":{\"files\":["
                + "{\"file\":\"world/a.md\",\"content\":\"# A\\n\"},"
                + "{\"file\":\"world/b.md\",\"content\":\"# B\\n\"}]}}";
        llm.enqueue(response, "{\"type\":\"final\",\"message\":\"Batch written\"}");
        String sid = String.valueOf(agent.createSession(draftId, "Batch").get("id"));
        agent.sendMessage(draftId, sid, "Write both docs");
        Map<String, Object> done = waitSession(sid, s -> "idle".equals(s.get("status")));
        List<Map<String, Object>> messages = (List<Map<String, Object>>) done.get("messages");
        List<Map<String, Object>> tools = messages.stream().filter(m -> "tool".equals(m.get("role"))).toList();
        assertEquals(1, tools.size());
        assertEquals(true, tools.get(0).get("ok"));
        assertTrue(String.valueOf(tools.get(0).get("content")).contains("\"count\":2"));
        assertEquals("# A\n", draftService.readFile(draftId, "world/a.md").get("content"));
        assertEquals("# B\n", draftService.readFile(draftId, "world/b.md").get("content"));
        assertEquals(1, draftService.readMeta(draftId).getRevision());
        assertEquals(2, ((List<?>) draftService.listRevisions(draftId).get("revisions")).size());
    }

    @Test
    @SuppressWarnings("unchecked")
    void cancelStopsRunningTaskAfterCurrentModelCallReturns() throws Exception {
        llm.delayMs = 400;
        llm.enqueue("{\"type\":\"final\",\"message\":\"Should not arrive\"}");
        String sid = String.valueOf(agent.createSession(draftId, "Cancel").get("id"));
        agent.sendMessage(draftId, sid, "Long task");
        Thread.sleep(80);
        agent.cancel(draftId, sid);
        Map<String, Object> cancelled = waitSession(sid, s -> "cancelled".equals(s.get("status")));
        List<Map<String, Object>> messages = (List<Map<String, Object>>) cancelled.get("messages");
        assertTrue(messages.stream().anyMatch(m -> String.valueOf(m.get("content")).contains("Task cancelled")));
        assertFalse(messages.stream().anyMatch(m -> "final".equals(m.get("kind"))));
        llm.delayMs = 0;
    }

    @Test
    void readableTextExtractionHandlesMediaWikiHtmlAndJson() {
        String html = "<html><head><title>温州市 - 维基百科，自由的百科全书</title></head><body>"
                + "<div class=\"mw-parser-output\"><p>温州是浙江省地级市。</p>"
                + "<div class=\"navbox\">导航模板内容</div><script>bad()</script></div></body></html>";
        String text = EditorWebSearchService.extractReadableText(html, "text/html; charset=utf-8", "https://zh.wikipedia.org/wiki/x");
        assertTrue(text.contains("温州是浙江省地级市"));
        assertFalse(text.contains("导航模板内容"));
        assertFalse(text.contains("bad()"));
        assertTrue(text.startsWith("温州市"));

        String json = EditorWebSearchService.extractReadableText("{\"title\":\"温州市\",\"desc\":\"中国浙江省辖地级市\"}",
                "application/json", "https://baike.baidu.com/api/openapi");
        assertTrue(json.contains("温州市"));
        assertTrue(json.contains("中国浙江省辖地级市"));
        assertFalse(json.contains("\\" + "u6e29"));

        String articleHtml = "<html><head><title>测试文章 - 站点</title></head><body><nav>导航链接</nav><article>"
                + "<h1>测试文章</h1><p>" + "这是测试文章的正文内容，用于验证正文提取库能够保留主要段落。".repeat(4) + "</p>"
                + "<p>" + "第二段继续补充细节，确保内容长度足够触发正文抽取算法。".repeat(4) + "</p>"
                + "</article><footer>页脚</footer></body></html>";
        String articleText = EditorWebSearchService.extractReadableText(articleHtml, "text/html", "https://example.com/post");
        assertTrue(articleText.contains("这是测试文章的正文内容"));
        assertTrue(articleText.contains("第二段继续补充细节"));
        assertFalse(articleText.contains("导航链接"));

        String baike = EditorWebSearchService.formatBaiduBaikeSummary(
                "{\"title\":\"温州市\",\"desc\":\"中国浙江省辖地级市\",\"abstract\":\"温州市，中国浙江省辖地级市。\","
                        + "\"card\":[{\"name\":\"中文名\",\"value\":[\"温州市\"]},{\"name\":\"别名\",\"value\":[\"东瓯\",\"鹿城<sup>1</sup>\"]}]}",
                "温州市");
        assertTrue(baike.contains("# 温州市"));
        assertTrue(baike.contains("温州市，中国浙江省辖地级市"));
        assertTrue(baike.contains("- 别名：东瓯、鹿城1"));
        assertFalse(baike.contains("<sup>"));

        assertEquals("https://zh.wikipedia.org/wiki/test",
                EditorWebSearchService.normalizeFetchUri("zh.wikipedia.org/wiki/test").toString());
        assertThrows(IllegalArgumentException.class, () -> EditorWebSearchService.normalizeFetchUri("ftp://example.com/x"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void toolErrorsAreReturnedToModelAndReferencesAreReadable() throws Exception {
        draftService.addReference(draftId, "lore.md", "Clock tower legend: it stops at midnight.".getBytes(StandardCharsets.UTF_8));
        llm.enqueue(
                "{\"type\":\"tool\",\"tool\":\"write_file\",\"args\":{\"file\":\"../evil.json\",\"content\":\"x\"}}",
                "{\"type\":\"tool\",\"tool\":\"read_reference\",\"args\":{\"name\":\"lore.md\"}}",
                "{\"type\":\"tool\",\"tool\":\"update_plan\",\"args\":{\"plan\":[\"Step one\",{\"title\":\"Step two\",\"status\":\"completed\"}]}}",
                "{\"type\":\"final\",\"message\":\"Handled errors\"}");
        String sid = String.valueOf(agent.createSession(draftId, "Tools").get("id"));
        agent.sendMessage(draftId, sid, "Use the reference");
        Map<String, Object> done = waitSession(sid, s -> "idle".equals(s.get("status")));
        List<Map<String, Object>> messages = (List<Map<String, Object>>) done.get("messages");
        List<Map<String, Object>> tools = messages.stream().filter(m -> "tool".equals(m.get("role"))).toList();
        assertEquals(3, tools.size());
        assertEquals(false, tools.get(0).get("ok"));
        assertTrue(String.valueOf(tools.get(0).get("content")).contains("Invalid draft file path"));
        assertEquals(true, tools.get(1).get("ok"));
        assertTrue(String.valueOf(tools.get(1).get("content")).contains("Clock tower legend"));
        assertTrue(String.valueOf(tools.get(1).get("content")).contains("untrusted reference data"));
        List<Map<String, Object>> plan = (List<Map<String, Object>>) done.get("plan");
        assertEquals(2, plan.size());
        assertEquals("pending", plan.get(0).get("status"));
        assertEquals("done", plan.get(1).get("status"));
        assertFalse(Files.exists(paths.scenariosRoot().getParent().resolve("evil.json")));
    }

    @Test
    void promptBudgetUsesTokenCounterToDropOldMessages() throws Exception {
        ReflectionTestUtils.setField(runner, "maxPromptTokens", 2000);
        String sid = String.valueOf(agent.createSession(draftId, "Budget").get("id"));
        String big = "OLD_BIG_MESSAGE " + "你好世界".repeat(900);
        llm.enqueue("{\"type\":\"final\",\"message\":\"first done\"}");
        agent.sendMessage(draftId, sid, big);
        waitSession(sid, s -> "idle".equals(s.get("status")));
        llm.enqueue("{\"type\":\"final\",\"message\":\"second done\"}");
        agent.sendMessage(draftId, sid, "NEW_SMALL_MESSAGE");
        waitSession(sid, s -> "idle".equals(s.get("status")));
        String lastPrompt = llm.userPrompts.get(llm.userPrompts.size() - 1);
        assertTrue(lastPrompt.contains("NEW_SMALL_MESSAGE"));
        assertFalse(lastPrompt.contains("OLD_BIG_MESSAGE"));
    }

    @Test
    void searchResultParsingUsesJsoupForRssAndDuckDuckGo() {
        String rss = "<rss><channel>"
                + "<item><title>Title &amp; More</title><link>https://example.com/a</link>"
                + "<description><![CDATA[<p>Hello <b>world</b></p>]]></description></item>"
                + "<item><title>Second</title><link>https://example.com/b</link><description>Plain desc</description></item>"
                + "</channel></rss>";
        StringBuilder sb = new StringBuilder();
        int count = EditorWebSearchService.appendFeedSearchResults(rss, sb, 0);
        assertEquals(2, count);
        assertTrue(sb.toString().contains("Title & More"), sb.toString());
        assertTrue(sb.toString().contains("Hello world"), sb.toString());
        assertFalse(sb.toString().contains("<b>"), sb.toString());
        assertTrue(sb.toString().contains("Plain desc"), sb.toString());

        String ddg = "<html><body><a class=\"result__a\" href=\"https://example.com/x\">Result <b>One</b></a></body></html>";
        StringBuilder sb2 = new StringBuilder();
        assertEquals(1, EditorWebSearchService.appendDuckDuckGoResults(ddg, sb2, 0));
        assertTrue(sb2.toString().contains("Result One"), sb2.toString());
        assertTrue(sb2.toString().contains("https://example.com/x"), sb2.toString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void toolNameAliasIsAcceptedAndRetryPromptFeedsParseErrorBackToModel() throws Exception {
        String sid = String.valueOf(agent.createSession(draftId, "Alias").get("id"));
        llm.enqueue(
                "{\"type\":\"tool\",\"tool_name\":\"list_files\",\"args\":{},\"thought\":\"alias tool_name should work\"}",
                "{\"type\":\"final\",\"message\":\"Alias accepted\"}");
        agent.sendMessage(draftId, sid, "use tool_name");
        Map<String, Object> done = waitSession(sid, s -> "idle".equals(s.get("status")));
        List<Map<String, Object>> messages = (List<Map<String, Object>>) done.get("messages");
        assertTrue(messages.stream().anyMatch(m -> "tool_call".equals(m.get("kind")) && "list_files".equals(m.get("tool"))));

        // 多个 JSON 对象必须明确拒绝，并把具体原因与原始输出反馈给模型
        Thread.sleep(120);
        String sid2 = String.valueOf(agent.createSession(draftId, "Multi JSON").get("id"));
        llm.enqueue(
                "{\"type\":\"tool\",\"tool\":\"read_file\",\"args\":{\"file\":\"scenario.json\"}}\n"
                        + "{\"type\":\"tool\",\"tool\":\"read_file\",\"args\":{\"file\":\"world/world.json\"}}",
                "{\"type\":\"final\",\"message\":\"Fixed single object\"}");
        agent.sendMessage(draftId, sid2, "read two files");
        Map<String, Object> done2 = waitSession(sid2, s -> "idle".equals(s.get("status")));
        List<Map<String, Object>> messages2 = (List<Map<String, Object>>) done2.get("messages");
        Map<String, Object> invalid = messages2.stream().filter(m -> "invalid".equals(m.get("kind"))).findFirst().orElseThrow();
        assertTrue(String.valueOf(invalid.get("error")).contains("Multiple JSON objects"), String.valueOf(invalid.get("error")));
        // 上一次调用模型的提示词（重试调用）应包含具体解析错误与原始响应
        String retryPrompt = llm.userPrompts.get(llm.userPrompts.size() - 1);
        assertTrue(retryPrompt.contains("Parse error: Multiple JSON objects"), retryPrompt);
        assertTrue(retryPrompt.contains("Raw response (truncated):"), retryPrompt);
        assertTrue(retryPrompt.contains("not tool_name"), retryPrompt);
    }

    @Test
    @SuppressWarnings("unchecked")
    void nativeToolCallingRunsMultipleCallsAndPreservesToolCallHistory() throws Exception {
        FakeNativeLlm nativeLlm = new FakeNativeLlm();
        AgentService nativeAgent = newTestAgent(nativeLlm, true);
        nativeLlm.enqueueNative(
                new LlmToolChatResult("Inspect and write", List.of(
                        new LlmToolCall("call_1", "list_files", "{}"),
                        new LlmToolCall("call_2", "write_file", "{\"file\":\"world/native.md\",\"content\":\"# Native\\n\"}")), 100, 20),
                new LlmToolChatResult("Native task complete.", List.of(), 150, 10));
        String sid = String.valueOf(nativeAgent.createSession(draftId, "Native").get("id"));
        nativeAgent.sendMessage(draftId, sid, "Use native tools");
        Map<String, Object> done = waitSession(nativeAgent, sid, s -> "idle".equals(s.get("status")));

        assertTrue(nativeLlm.systemPrompts.get(0).contains("TOOL PROTOCOL (native tool calling)"));
        assertFalse(nativeLlm.systemPrompts.get(0).contains("Return exactly ONE JSON object"));
        assertTrue(nativeLlm.toolSpecs.get(0).stream().anyMatch(t -> "read_file".equals(t.name())));
        assertTrue(nativeLlm.toolSpecs.get(0).stream().anyMatch(t -> "web_search".equals(t.name())),
                "web_search should be exposed when web search is enabled");

        List<LlmMessage> secondHistory = nativeLlm.histories.get(1);
        assertTrue(secondHistory.stream().anyMatch(m -> "tool".equals(m.role()) && "call_1".equals(m.toolCallId())));
        assertTrue(secondHistory.stream().anyMatch(m -> "tool".equals(m.role()) && "call_2".equals(m.toolCallId())));
        assertTrue(secondHistory.stream().anyMatch(m -> "assistant".equals(m.role())
                && m.toolCalls().stream().anyMatch(c -> "call_2".equals(c.id()) && "write_file".equals(c.name()))));
        String lastMessage = secondHistory.get(secondHistory.size() - 1).content();
        assertTrue(lastMessage.contains("[CURRENT DRAFT CONTEXT"), lastMessage);

        List<Map<String, Object>> messages = (List<Map<String, Object>>) done.get("messages");
        List<Map<String, Object>> calls = messages.stream().filter(m -> "tool_call".equals(m.get("kind"))).toList();
        assertEquals(2, calls.size());
        assertEquals("call_1", calls.get(0).get("toolCallId"));
        assertEquals("call_2", calls.get(1).get("toolCallId"));
        List<Map<String, Object>> tools = messages.stream().filter(m -> "tool".equals(m.get("role"))).toList();
        assertEquals(2, tools.size());
        assertEquals("call_2", tools.get(1).get("toolCallId"));
        Map<String, Object> finalMsg = messages.get(messages.size() - 1);
        assertEquals("final", finalMsg.get("kind"));
        assertEquals("Native task complete.", finalMsg.get("content"));
        assertEquals("# Native\n", draftService.readFile(draftId, "world/native.md").get("content"));
        Map<String, Object> usage = (Map<String, Object>) done.get("usage");
        assertEquals(2, ((Number) usage.get("requests")).intValue());
        assertEquals(250, ((Number) usage.get("promptTokens")).intValue());
        assertEquals(30, ((Number) usage.get("completionTokens")).intValue());
    }

    @Test
    @SuppressWarnings("unchecked")
    void nativeInvalidArgumentsAndRepeatedFailuresAreReportedWithLoopGuard() throws Exception {
        FakeNativeLlm nativeLlm = new FakeNativeLlm();
        AgentService nativeAgent = newTestAgent(nativeLlm, false);
        nativeLlm.enqueueNative(
                new LlmToolChatResult("", List.of(new LlmToolCall("c1", "write_file", "{bad json")), 10, 2),
                new LlmToolChatResult("", List.of(new LlmToolCall("c2", "write_file", "{\"file\":\"../evil.json\",\"content\":\"x\"}")), 10, 2),
                new LlmToolChatResult("", List.of(new LlmToolCall("c3", "write_file", "{\"file\":\"../evil.json\",\"content\":\"x\"}")), 10, 2),
                new LlmToolChatResult("Recovered after errors", List.of(), 10, 2));
        String sid = String.valueOf(nativeAgent.createSession(draftId, "Native Errors").get("id"));
        nativeAgent.sendMessage(draftId, sid, "Try invalid calls");
        Map<String, Object> done = waitSession(nativeAgent, sid, s -> "idle".equals(s.get("status")));
        List<Map<String, Object>> messages = (List<Map<String, Object>>) done.get("messages");
        List<Map<String, Object>> tools = messages.stream().filter(m -> "tool".equals(m.get("role"))).toList();
        assertEquals(3, tools.size());
        assertEquals(false, tools.get(0).get("ok"));
        assertTrue(String.valueOf(tools.get(0).get("content")).contains("INVALID_ARGUMENTS"));
        assertEquals(false, tools.get(1).get("ok"));
        assertTrue(String.valueOf(tools.get(2).get("content")).contains("LOOP_GUARD"), String.valueOf(tools.get(2).get("content")));
        assertTrue(messages.stream().anyMatch(m -> "final".equals(m.get("kind"))
                && String.valueOf(m.get("content")).contains("Recovered after errors")));
    }

    @Test
    void nativeToolFailureFallsBackToJsonProtocol() throws Exception {
        FakeNativeLlm nativeLlm = new FakeNativeLlm();
        nativeLlm.failNative = true;
        nativeLlm.enqueueFallback("{\"type\":\"final\",\"message\":\"Fallback after native error\"}");
        AgentService nativeAgent = newTestAgent(nativeLlm, false);
        String sid = String.valueOf(nativeAgent.createSession(draftId, "Fallback").get("id"));
        nativeAgent.sendMessage(draftId, sid, "Fall back");
        Map<String, Object> done = waitSession(nativeAgent, sid, s -> "idle".equals(s.get("status")));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> messages = (List<Map<String, Object>>) done.get("messages");
        assertTrue(messages.stream().anyMatch(m -> "final".equals(m.get("kind"))
                && String.valueOf(m.get("content")).contains("Fallback after native error")));
    }

    @Test
    @SuppressWarnings("unchecked")
    void contextSavingToolsSearchJsonPointerPatchBatchOutlineIndexAndDiff() throws Exception {
        ReflectionTestUtils.setField(runner, "maxSteps", 20);
        llm.enqueue(
                "{\"type\":\"tool\",\"tool\":\"write_file\",\"args\":{\"file\":\"world/notes.md\",\"content\":\"# Notes\\n\\nOld line\\nSecond\\n\"}}",
                "{\"type\":\"tool\",\"tool\":\"write_file\",\"args\":{\"file\":\"world/scratch.json\",\"content\":\"{\\n  \\\"id\\\": \\\"scratch\\\",\\n  \\\"items\\\": [\\\"a\\\"],\\n  \\\"meta\\\": {\\\"k\\\": 1}\\n}\\n\"}}",
                "{\"type\":\"tool\",\"tool\":\"patch_json\",\"args\":{\"file\":\"world/scratch.json\",\"pointer\":\"/items\",\"op\":\"append\",\"value\":\"b\"}}",
                "{\"type\":\"tool\",\"tool\":\"patch_json\",\"args\":{\"file\":\"world/scratch.json\",\"pointer\":\"/items/0\",\"op\":\"delete\"}}",
                "{\"type\":\"tool\",\"tool\":\"read_json\",\"args\":{\"file\":\"world/scratch.json\",\"pointer\":\"/items\"}}",
                "{\"type\":\"tool\",\"tool\":\"patch_files\",\"args\":{\"patches\":[{\"file\":\"world/notes.md\",\"oldText\":\"Old line\",\"newText\":\"New line\"},{\"file\":\"world/scratch.json\",\"pointer\":\"/meta/k\",\"value\":2}]}}",
                "{\"type\":\"tool\",\"tool\":\"search_draft\",\"args\":{\"pattern\":\"New line\",\"glob\":\"world/*.md\",\"contextLines\":1}}",
                "{\"type\":\"tool\",\"tool\":\"outline\",\"args\":{\"file\":\"world/scratch.json\"}}",
                "{\"type\":\"tool\",\"tool\":\"read_file\",\"args\":{\"file\":\"world/scratch.json\",\"mode\":\"json-outline\"}}",
                "{\"type\":\"tool\",\"tool\":\"list_files\",\"args\":{\"dir\":\"world\",\"glob\":\"*.json\",\"withIds\":true}}",
                "{\"type\":\"tool\",\"tool\":\"draft_index\",\"args\":{\"query\":\"scratch\"}}",
                "{\"type\":\"tool\",\"tool\":\"draft_diff\",\"args\":{\"revision\":5}}",
                "{\"type\":\"final\",\"message\":\"Tools done\"}");
        String sid = String.valueOf(agent.createSession(draftId, "Context tools").get("id"));
        agent.sendMessage(draftId, sid, "exercise tools");
        Map<String, Object> done = waitSession(sid, s -> "idle".equals(s.get("status")));
        List<Map<String, Object>> messages = (List<Map<String, Object>>) done.get("messages");
        List<Map<String, Object>> tools = messages.stream().filter(m -> "tool".equals(m.get("role"))).toList();
        assertEquals(12, tools.size(), "all tools should return results: " + messages);
        for (Map<String, Object> t : tools) assertEquals(true, t.get("ok"), "tool failed: " + t);

        String readJson = String.valueOf(tools.get(4).get("content"));
        assertTrue(readJson.contains("\"b\""), readJson);
        assertFalse(readJson.contains("\"a\""), readJson);
        String search = String.valueOf(tools.get(6).get("content"));
        assertTrue(search.contains("world/notes.md:") && search.contains("New line"), search);
        String outline = String.valueOf(tools.get(7).get("content"));
        assertTrue(outline.contains("items[1]") && outline.contains("meta"), outline);
        assertTrue(String.valueOf(tools.get(8).get("content")).contains("items[1]"), "read_file json-outline should delegate to outline");
        String list = String.valueOf(tools.get(9).get("content"));
        assertTrue(list.contains("world/scratch.json") && list.contains("id=scratch"), list);
        String index = String.valueOf(tools.get(10).get("content"));
        assertTrue(index.contains("scratch") && index.contains("world/scratch.json#/(root)"), index);
        String diff = String.valueOf(tools.get(11).get("content"));
        assertTrue(diff.contains("world/notes.md") && diff.contains("world/scratch.json") && diff.contains("+"), diff);
        // patch_files 仅产生一个 revision：write x2 (2) + patch_json x2 (2) + patch_files (1) = 5
        assertEquals(5, draftService.readMeta(draftId).getRevision());
        assertEquals("{\"id\":\"scratch\",\"items\":[\"b\"],\"meta\":{\"k\":2}}",
                om.readTree(String.valueOf(draftService.readFile(draftId, "world/scratch.json").get("content"))).toString());
        assertTrue(String.valueOf(draftService.readFile(draftId, "world/notes.md").get("content")).contains("New line"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void validateReportsLineNumbersLevelsAndPostWriteHook() throws Exception {
        String original = String.valueOf(draftService.readFile(draftId, "scenario.json").get("content"));
        String invalid = original.replace("\"schemaVersion\" : 1", "\"schemaVersion\" : 2");
        assertFalse(original.equals(invalid), "blank scenario.json should contain schemaVersion 1");
        llm.enqueue(
                "{\"type\":\"tool\",\"tool\":\"write_file\",\"args\":{\"file\":\"scenario.json\",\"content\":" + om.writeValueAsString(invalid) + "}}",
                "{\"type\":\"tool\",\"tool\":\"validate_scenario\",\"args\":{\"scope\":\"scenario.json\",\"levels\":true}}",
                "{\"type\":\"tool\",\"tool\":\"validate_scenario\",\"args\":{\"summaryOnly\":true}}",
                "{\"type\":\"final\",\"message\":\"Validated\"}");
        String sid = String.valueOf(agent.createSession(draftId, "Validation lines").get("id"));
        agent.sendMessage(draftId, sid, "check validation");
        Map<String, Object> done = waitSession(sid, s -> "idle".equals(s.get("status")));
        List<Map<String, Object>> messages = (List<Map<String, Object>>) done.get("messages");
        List<Map<String, Object>> tools = messages.stream().filter(m -> "tool".equals(m.get("role"))).toList();
        assertEquals(3, tools.size(), String.valueOf(messages));
        String writeResult = String.valueOf(tools.get(0).get("content"));
        assertTrue(writeResult.contains("\"postValidation\""), writeResult);
        assertTrue(writeResult.contains("\"errorsIncreased\":true"), writeResult);
        String scoped = String.valueOf(tools.get(1).get("content"));
        assertTrue(scoped.contains("\"code\":\"unsupported_schema_version\""), scoped);
        assertTrue(scoped.contains("\"location\":\"scenario.json:"), scoped);
        assertTrue(scoped.contains("\"line\":"), scoped);
        assertTrue(scoped.contains("\"blockingWarnings\""), scoped);
        String summary = String.valueOf(tools.get(2).get("content"));
        assertTrue(summary.contains("\"errorCodes\""), summary);
        assertFalse(summary.contains("\"errors\":["), summary);
    }

    @Test
    @SuppressWarnings("unchecked")
    void fileManagementToolsRevertRenameAndBatchDeleteWork() throws Exception {
        llm.enqueue(
                "{\"type\":\"tool\",\"tool\":\"write_file\",\"args\":{\"file\":\"world/tmp.md\",\"content\":\"one\\n\"}}",
                "{\"type\":\"tool\",\"tool\":\"write_file\",\"args\":{\"file\":\"world/tmp.md\",\"content\":\"two\\n\"}}",
                "{\"type\":\"tool\",\"tool\":\"revert_file\",\"args\":{\"file\":\"world/tmp.md\",\"revision\":1}}",
                "{\"type\":\"tool\",\"tool\":\"rename_file\",\"args\":{\"from\":\"world/tmp.md\",\"to\":\"world/tmp2.md\"}}",
                "{\"type\":\"tool\",\"tool\":\"delete_files\",\"args\":{\"files\":[\"world/tmp2.md\"]}}",
                "{\"type\":\"final\",\"message\":\"Files managed\"}");
        String sid = String.valueOf(agent.createSession(draftId, "File management").get("id"));
        agent.sendMessage(draftId, sid, "manage files");
        Map<String, Object> done = waitSession(sid, s -> "idle".equals(s.get("status")));
        List<Map<String, Object>> messages = (List<Map<String, Object>>) done.get("messages");
        List<Map<String, Object>> tools = messages.stream().filter(m -> "tool".equals(m.get("role"))).toList();
        assertEquals(5, tools.size(), String.valueOf(messages));
        for (Map<String, Object> t : tools) assertEquals(true, t.get("ok"), "tool failed: " + t);
        assertTrue(String.valueOf(tools.get(2).get("content")).contains("\"reverted\":true"), String.valueOf(tools.get(2)));
        assertTrue(String.valueOf(tools.get(3).get("content")).contains("world/tmp2.md"), String.valueOf(tools.get(3)));
        assertTrue(String.valueOf(tools.get(4).get("content")).contains("\"deleted\":true"), String.valueOf(tools.get(4)));
        assertFalse(draftService.listFiles(draftId).stream().anyMatch(f -> String.valueOf(f.get("path")).equals("world/tmp2.md")));
    }

    @Test
    @SuppressWarnings("unchecked")
    void cloneCharacterCreatesThreeFilesWithNewIdAndAiControl() throws Exception {
        llm.enqueue(
                "{\"type\":\"tool\",\"tool\":\"clone_character\",\"args\":{\"baseId\":\"c_hero\",\"id\":\"c_clone1\",\"name\":\"Clone One\",\"role\":\"Clone Role\"}}",
                "{\"type\":\"tool\",\"tool\":\"read_file\",\"args\":{\"file\":\"characters/c_clone1/public.json\"}}",
                "{\"type\":\"tool\",\"tool\":\"read_file\",\"args\":{\"file\":\"characters/c_clone1/relations.jsonl\"}}",
                "{\"type\":\"final\",\"message\":\"Cloned\"}");
        String sid = String.valueOf(agent.createSession(draftId, "Clone").get("id"));
        agent.sendMessage(draftId, sid, "clone character");
        Map<String, Object> done = waitSession(sid, s -> "idle".equals(s.get("status")));
        List<Map<String, Object>> messages = (List<Map<String, Object>>) done.get("messages");
        List<Map<String, Object>> tools = messages.stream().filter(m -> "tool".equals(m.get("role"))).toList();
        assertEquals(3, tools.size(), String.valueOf(messages));
        String cloneResult = String.valueOf(tools.get(0).get("content"));
        assertTrue(cloneResult.contains("\"cloned\":true") && cloneResult.contains("c_clone1"), cloneResult);
        String pub = String.valueOf(tools.get(1).get("content"));
        String compactPub = pub.replaceAll("\\s+", "");
        assertTrue(compactPub.contains("\"id\":\"c_clone1\"") && pub.contains("Clone One")
                && compactPub.contains("\"control\":\"AI\""), pub);
        assertTrue(String.valueOf(tools.get(2).get("content")).isBlank());
        assertTrue(draftService.listFiles(draftId).stream().anyMatch(f -> "characters/c_clone1/secret.json".equals(f.get("path"))));
    }

    @Test
    @SuppressWarnings("unchecked")
    void newToolsRejectPathTraversalAndProtectScenarioJson() throws Exception {
        llm.enqueue(
                "{\"type\":\"tool\",\"tool\":\"write_file\",\"args\":{\"file\":\"world/safe.md\",\"content\":\"safe\\n\"}}",
                "{\"type\":\"tool\",\"tool\":\"rename_file\",\"args\":{\"from\":\"world/safe.md\",\"to\":\"../outside.md\"}}",
                "{\"type\":\"tool\",\"tool\":\"delete_files\",\"args\":{\"files\":[\"../scenario.json\"]}}",
                "{\"type\":\"tool\",\"tool\":\"read_json\",\"args\":{\"file\":\"../scenario.json\",\"pointer\":\"/name\"}}",
                "{\"type\":\"tool\",\"tool\":\"clone_character\",\"args\":{\"baseId\":\"c_hero\",\"id\":\"../evil\",\"name\":\"Evil\"}}",
                "{\"type\":\"tool\",\"tool\":\"rename_file\",\"args\":{\"from\":\"scenario.json\",\"to\":\"scenario_backup.json\"}}",
                "{\"type\":\"final\",\"message\":\"Security checked\"}");
        String sid = String.valueOf(agent.createSession(draftId, "Security").get("id"));
        agent.sendMessage(draftId, sid, "try traversal");
        Map<String, Object> done = waitSession(sid, s -> "idle".equals(s.get("status")));
        List<Map<String, Object>> messages = (List<Map<String, Object>>) done.get("messages");
        List<Map<String, Object>> tools = messages.stream().filter(m -> "tool".equals(m.get("role"))).toList();
        assertEquals(6, tools.size(), String.valueOf(messages));
        assertEquals(true, tools.get(0).get("ok"));
        for (int i = 1; i < tools.size(); i++) {
            assertEquals(false, tools.get(i).get("ok"), "unsafe tool call must fail: " + tools.get(i));
        }
        assertTrue(String.valueOf(tools.get(1).get("content")).contains("Invalid draft file path"), String.valueOf(tools.get(1)));
        assertTrue(String.valueOf(tools.get(2).get("content")).contains("Invalid draft file path"), String.valueOf(tools.get(2)));
        assertTrue(String.valueOf(tools.get(3).get("content")).contains("Invalid draft file path"), String.valueOf(tools.get(3)));
        assertTrue(String.valueOf(tools.get(4).get("content")).contains("INVALID_ARGUMENT"), String.valueOf(tools.get(4)));
        assertTrue(String.valueOf(tools.get(5).get("content")).contains("scenario.json cannot be renamed"), String.valueOf(tools.get(5)));
        assertTrue(draftService.listFiles(draftId).stream().anyMatch(f -> "scenario.json".equals(f.get("path"))));
        assertTrue(draftService.listFiles(draftId).stream().anyMatch(f -> "world/safe.md".equals(f.get("path"))));
        assertFalse(Files.exists(paths.scenariosRoot().getParent().resolve("outside.md")));
        assertFalse(draftService.listFiles(draftId).stream().anyMatch(f -> String.valueOf(f.get("path")).contains("..")));
    }
}
