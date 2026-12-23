package com.wanxiang.engine.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.support.LogRedactor;
import dev.langchain4j.agent.tool.ToolSpecification;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 运行时模型配置（引导页 / API 设置页填写）：
 * - 默认值来自 application.yml / 环境变量；
 * - 如果本地 config/llm-settings.json 存在，则覆盖默认值（API Key 只保存在本地，不会由 GET 接口返回明文）；
 * - 保存后立即生效，无需重启；MockLlmService 与 OpenAiLlmService 都委托这里按当前配置选择真实模型或离线 Mock；
 * - 与游戏共用并发限制（真实调用通过 OpenAiLlmService 内部的 semaphore 控制）。
 */
@Slf4j
@Component
public class LlmRuntimeConfig {

    public static class Settings {
        private boolean mock = true;
        private String provider = "";
        private String baseUrl = "https://api.openai.com/v1";
        private String apiKey = "";
        private String model = "gpt-4o-mini";
        private int timeoutSeconds = 60;
        private boolean jsonMode = true;
        private String effort = "high";
        private double temperature = 0.7;
        private int maxTokens = 16384;
        private boolean webSearchEnabled = false;
        private String webSearchUrl = "https://www.bing.com/search?format=rss&q={query}";
        // 剧本创作/编辑专用覆盖（可选）：不影响游戏回合的模型参数
        private boolean editorProfileEnabled = false;
        private String editorModel = "";
        private String editorEffort = "";
        private double editorTemperature = 0.4;
        private int editorMaxTokens = 16384;
        // 角色 Agent 单次上下文 token 预算（0 表示不压缩）
        private int characterMaxTokens = 6500;
        private int factsMaxTokens = 9000;
        private int narrativeMaxTokens = 5000;
        private int recorderMaxTokens = 5000;
        private int reviewerMaxTokens = 14000;

        public boolean isMock() { return mock; }
        public void setMock(boolean mock) { this.mock = mock; }
        public String getProvider() { return provider; }
        public void setProvider(String provider) { this.provider = provider; }
        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }
        public int getTimeoutSeconds() { return timeoutSeconds; }
        public void setTimeoutSeconds(int timeoutSeconds) { this.timeoutSeconds = timeoutSeconds; }
        public boolean isJsonMode() { return jsonMode; }
        public void setJsonMode(boolean jsonMode) { this.jsonMode = jsonMode; }
        public String getEffort() { return effort; }
        public void setEffort(String effort) { this.effort = effort; }
        public double getTemperature() { return temperature; }
        public void setTemperature(double temperature) { this.temperature = temperature; }
        public int getMaxTokens() { return maxTokens; }
        public void setMaxTokens(int maxTokens) { this.maxTokens = maxTokens; }
        public boolean isWebSearchEnabled() { return webSearchEnabled; }
        public void setWebSearchEnabled(boolean webSearchEnabled) { this.webSearchEnabled = webSearchEnabled; }
        public String getWebSearchUrl() { return webSearchUrl; }
        public void setWebSearchUrl(String webSearchUrl) { this.webSearchUrl = webSearchUrl; }
        public boolean isEditorProfileEnabled() { return editorProfileEnabled; }
        public void setEditorProfileEnabled(boolean editorProfileEnabled) { this.editorProfileEnabled = editorProfileEnabled; }
        public String getEditorModel() { return editorModel; }
        public void setEditorModel(String editorModel) { this.editorModel = editorModel; }
        public String getEditorEffort() { return editorEffort; }
        public void setEditorEffort(String editorEffort) { this.editorEffort = editorEffort; }
        public double getEditorTemperature() { return editorTemperature; }
        public void setEditorTemperature(double editorTemperature) { this.editorTemperature = editorTemperature; }
        public int getEditorMaxTokens() { return editorMaxTokens; }
        public void setEditorMaxTokens(int editorMaxTokens) { this.editorMaxTokens = editorMaxTokens; }
        public int getCharacterMaxTokens() { return characterMaxTokens; }
        public void setCharacterMaxTokens(int characterMaxTokens) { this.characterMaxTokens = characterMaxTokens; }
        public int getFactsMaxTokens() { return factsMaxTokens; }
        public void setFactsMaxTokens(int factsMaxTokens) { this.factsMaxTokens = factsMaxTokens; }
        public int getNarrativeMaxTokens() { return narrativeMaxTokens; }
        public void setNarrativeMaxTokens(int narrativeMaxTokens) { this.narrativeMaxTokens = narrativeMaxTokens; }
        public int getRecorderMaxTokens() { return recorderMaxTokens; }
        public void setRecorderMaxTokens(int recorderMaxTokens) { this.recorderMaxTokens = recorderMaxTokens; }
        public int getReviewerMaxTokens() { return reviewerMaxTokens; }
        public void setReviewerMaxTokens(int reviewerMaxTokens) { this.reviewerMaxTokens = reviewerMaxTokens; }

        Settings copy() {
            Settings s = new Settings();
            s.mock = mock;
            s.provider = provider;
            s.baseUrl = baseUrl;
            s.apiKey = apiKey;
            s.model = model;
            s.timeoutSeconds = timeoutSeconds;
            s.jsonMode = jsonMode;
            s.effort = effort;
            s.temperature = temperature;
            s.maxTokens = maxTokens;
            s.webSearchEnabled = webSearchEnabled;
            s.webSearchUrl = webSearchUrl;
            s.editorProfileEnabled = editorProfileEnabled;
            s.editorModel = editorModel;
            s.editorEffort = editorEffort;
            s.editorTemperature = editorTemperature;
            s.editorMaxTokens = editorMaxTokens;
            s.characterMaxTokens = characterMaxTokens;
            s.factsMaxTokens = factsMaxTokens;
            s.narrativeMaxTokens = narrativeMaxTokens;
            s.recorderMaxTokens = recorderMaxTokens;
            s.reviewerMaxTokens = reviewerMaxTokens;
            return s;
        }

        boolean sameAs(Settings o) {
            return o != null && mock == o.mock
                    && Objects.equals(provider, o.provider)
                    && Objects.equals(baseUrl, o.baseUrl)
                    && Objects.equals(apiKey, o.apiKey)
                    && Objects.equals(model, o.model)
                    && timeoutSeconds == o.timeoutSeconds
                    && jsonMode == o.jsonMode
                    && Objects.equals(effort, o.effort)
                    && Double.compare(temperature, o.temperature) == 0
                    && maxTokens == o.maxTokens
                    && webSearchEnabled == o.webSearchEnabled
                    && Objects.equals(webSearchUrl, o.webSearchUrl)
                    && editorProfileEnabled == o.editorProfileEnabled
                    && Objects.equals(editorModel, o.editorModel)
                    && Objects.equals(editorEffort, o.editorEffort)
                    && Double.compare(editorTemperature, o.editorTemperature) == 0
                    && editorMaxTokens == o.editorMaxTokens
                    && characterMaxTokens == o.characterMaxTokens
                    && factsMaxTokens == o.factsMaxTokens
                    && narrativeMaxTokens == o.narrativeMaxTokens
                    && recorderMaxTokens == o.recorderMaxTokens
                    && reviewerMaxTokens == o.reviewerMaxTokens;
        }
    }

    private record Holder(Settings settings, OpenAiLlmService real, MockLlmService mock) {}

    private final ObjectMapper om;
    private final String settingsFile;
    private final Settings defaults;
    private volatile Settings settings;
    private final Map<String, Holder> holders = new ConcurrentHashMap<>();

    public LlmRuntimeConfig(
            ObjectMapper om, String settingsFile, boolean mock, String baseUrl, String apiKey, String model,
            int timeoutSeconds, boolean jsonMode, String effort, double temperature, int maxTokens) {
        this(om, settingsFile, mock, baseUrl, apiKey, model, timeoutSeconds, jsonMode, effort, temperature, maxTokens,
                false, "https://www.bing.com/search?format=rss&q={query}", false, "", "", 0.4, 16384, 6500,
                9000, 5000, 5000, 14000);
    }

    public LlmRuntimeConfig(
            ObjectMapper om, String settingsFile, boolean mock, String baseUrl, String apiKey, String model,
            int timeoutSeconds, boolean jsonMode, String effort, double temperature, int maxTokens,
            boolean webSearchEnabled, String webSearchUrl) {
        this(om, settingsFile, mock, baseUrl, apiKey, model, timeoutSeconds, jsonMode, effort, temperature, maxTokens,
                webSearchEnabled, webSearchUrl, false, "", "", 0.4, 16384, 6500, 9000, 5000, 5000, 14000);
    }

    @Autowired
    public LlmRuntimeConfig(
            ObjectMapper om,
            @Value("${wanxiang.llm.settings-file:config/llm-settings.json}") String settingsFile,
            @Value("${wanxiang.llm.mock:true}") boolean mock,
            @Value("${wanxiang.llm.base-url:https://api.openai.com/v1}") String baseUrl,
            @Value("${wanxiang.llm.api-key:}") String apiKey,
            @Value("${wanxiang.llm.model:gpt-4o-mini}") String model,
            @Value("${wanxiang.llm.timeout-seconds:60}") int timeoutSeconds,
            @Value("${wanxiang.llm.json-mode:true}") boolean jsonMode,
            @Value("${wanxiang.llm.effort:high}") String effort,
            @Value("${wanxiang.llm.temperature:0.7}") double temperature,
            @Value("${wanxiang.llm.max-tokens:16384}") int maxTokens,
            @Value("${wanxiang.editor.web-search.enabled:false}") boolean webSearchEnabled,
            @Value("${wanxiang.editor.web-search.url:https://www.bing.com/search?format=rss&q={query}}") String webSearchUrl,
            @Value("${wanxiang.llm.editor.enabled:false}") boolean editorProfileEnabled,
            @Value("${wanxiang.llm.editor.model:}") String editorModel,
            @Value("${wanxiang.llm.editor.effort:}") String editorEffort,
            @Value("${wanxiang.llm.editor.temperature:0.4}") double editorTemperature,
            @Value("${wanxiang.llm.editor.max-tokens:16384}") int editorMaxTokens,
            @Value("${wanxiang.context.character-max-tokens:6500}") int characterMaxTokens,
            @Value("${wanxiang.context.facts-max-tokens:9000}") int factsMaxTokens,
            @Value("${wanxiang.context.narrative-max-tokens:5000}") int narrativeMaxTokens,
            @Value("${wanxiang.context.recorder-max-tokens:5000}") int recorderMaxTokens,
            @Value("${wanxiang.context.reviewer-max-tokens:14000}") int reviewerMaxTokens) {
        this.om = om;
        this.settingsFile = settingsFile == null || settingsFile.isBlank() ? "config/llm-settings.json" : settingsFile.trim();
        Settings d = new Settings();
        d.setMock(mock);
        d.setBaseUrl(normalizeBaseUrl(baseUrl));
        d.setApiKey(apiKey == null ? "" : apiKey.trim());
        d.setModel(model == null || model.isBlank() ? "gpt-4o-mini" : model.trim());
        d.setTimeoutSeconds(timeoutSeconds);
        d.setJsonMode(jsonMode);
        d.setEffort(effort == null ? "" : effort.trim());
        d.setTemperature(temperature);
        d.setMaxTokens(maxTokens);
        d.setWebSearchEnabled(webSearchEnabled);
        d.setWebSearchUrl(webSearchUrl == null || webSearchUrl.isBlank()
                ? "https://www.bing.com/search?format=rss&q={query}" : webSearchUrl.trim());
        d.setEditorProfileEnabled(editorProfileEnabled);
        d.setEditorModel(editorModel == null ? "" : editorModel.trim());
        d.setEditorEffort(editorEffort == null ? "" : editorEffort.trim());
        d.setEditorTemperature(clampDouble(editorTemperature, 0.0, 2.0, 0.4));
        d.setEditorMaxTokens(clampInt(editorMaxTokens, 256, 65536, 16384));
        d.setCharacterMaxTokens(clampInt(characterMaxTokens, 0, 65536, 6500));
        d.setFactsMaxTokens(clampInt(factsMaxTokens, 0, 131072, 9000));
        d.setNarrativeMaxTokens(clampInt(narrativeMaxTokens, 0, 131072, 5000));
        d.setRecorderMaxTokens(clampInt(recorderMaxTokens, 0, 131072, 5000));
        d.setReviewerMaxTokens(clampInt(reviewerMaxTokens, 0, 131072, 14000));
        this.defaults = d.copy();
        this.settings = load(defaults);
        log.info("模型配置已加载：mode={}，baseUrl={}，model={}，hasApiKey={}，settingsFile={}",
                useRealModel() ? "openai-compatible" : "mock", LogRedactor.redact(this.settings.getBaseUrl()),
                this.settings.getModel(), !blank(this.settings.getApiKey()), this.settingsFile);
    }

    public Settings current() {
        return settings.copy();
    }

    public boolean useRealModel() {
        return useReal(settings);
    }

    private boolean useReal(Settings s) {
        return s != null && !s.isMock() && !blank(s.getBaseUrl()) && !blank(s.getModel())
                && (!blank(s.getApiKey()) || isLocalBaseUrl(s.getBaseUrl()));
    }

    /** 本地/内网端点（Ollama、LM Studio 等）允许不填 API Key */
    public static boolean isLocalBaseUrl(String url) {
        if (blank(url)) return false;
        try {
            URI uri = URI.create(url.trim());
            String host = uri.getHost();
            if (host == null) return false;
            host = host.toLowerCase(Locale.ROOT);
            if (host.equals("localhost") || host.equals("::1") || host.equals("[::1]") || host.equals("0.0.0.0")
                    || host.equals("host.docker.internal") || host.endsWith(".local")) {
                return true;
            }
            return host.matches("^127(\\.\\d{1,3}){3}$")
                    || host.matches("^10(\\.\\d{1,3}){3}$")
                    || host.matches("^192\\.168(\\.\\d{1,3}){2}$")
                    || host.matches("^172\\.(1[6-9]|2\\d|3[0-1])(\\.\\d{1,3}){2}$");
        } catch (Exception e) {
            return false;
        }
    }

    /** 模型提供商预设（OpenAI 兼容端点）；apiKey 可留空的本地端点 requiresApiKey=false */
    public static List<Map<String, Object>> providerPresets() {
        List<Map<String, Object>> out = new java.util.ArrayList<>();
        out.add(preset("deepseek", "DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat", true,
                "DeepSeek 官方 OpenAI 兼容接口"));
        out.add(preset("openai", "OpenAI", "https://api.openai.com/v1", "gpt-4o-mini", true,
                "OpenAI 官方接口"));
        out.add(preset("openrouter", "OpenRouter", "https://openrouter.ai/api/v1", "deepseek/deepseek-chat", true,
                "OpenRouter 聚合网关（模型名按 OpenRouter 格式填写）"));
        out.add(preset("ollama", "Ollama (Local)", "http://localhost:11434/v1", "qwen2.5:7b", false,
                "本机 Ollama，无需 API Key；请先在 Ollama 拉取对应模型"));
        out.add(preset("lmstudio", "LM Studio (Local)", "http://localhost:1234/v1", "local-model", false,
                "本机 LM Studio，无需 API Key；模型名以 LM Studio 加载的为准"));
        out.add(preset("custom", "Custom OpenAI-compatible", "", "", true,
                "自定义 OpenAI 兼容服务（Base URL 需以 /v1 结尾或服务实际前缀为准）"));
        return out;
    }

    private static Map<String, Object> preset(String id, String name, String baseUrl, String model,
                                              boolean requiresApiKey, String note) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("name", name);
        m.put("baseUrl", baseUrl);
        m.put("model", model);
        m.put("requiresApiKey", requiresApiKey);
        m.put("note", note);
        return m;
    }

    public synchronized Map<String, Object> publicView() {
        Settings s = settings;
        boolean real = useReal(s);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("configured", real);
        out.put("useRealModel", real);
        out.put("mock", !real);
        out.put("offline", s.isMock());
        out.put("provider", s.getProvider());
        out.put("localBaseUrl", isLocalBaseUrl(s.getBaseUrl()));
        out.put("baseUrl", s.getBaseUrl());
        out.put("model", s.getModel());
        out.put("hasApiKey", !blank(s.getApiKey()));
        out.put("apiKeyMasked", mask(s.getApiKey()));
        out.put("timeoutSeconds", s.getTimeoutSeconds());
        out.put("temperature", s.getTemperature());
        out.put("effort", s.getEffort());
        out.put("maxTokens", s.getMaxTokens());
        out.put("webSearchEnabled", s.isWebSearchEnabled());
        out.put("webSearchUrl", s.getWebSearchUrl());
        out.put("editorProfileEnabled", s.isEditorProfileEnabled());
        out.put("editorModel", s.getEditorModel());
        out.put("editorEffort", s.getEditorEffort());
        out.put("editorTemperature", s.getEditorTemperature());
        out.put("editorMaxTokens", s.getEditorMaxTokens());
        out.put("characterMaxTokens", s.getCharacterMaxTokens());
        out.put("factsMaxTokens", s.getFactsMaxTokens());
        out.put("narrativeMaxTokens", s.getNarrativeMaxTokens());
        out.put("recorderMaxTokens", s.getRecorderMaxTokens());
        out.put("reviewerMaxTokens", s.getReviewerMaxTokens());
        return out;
    }

    public boolean isWebSearchEnabled() {
        return settings.isWebSearchEnabled();
    }

    public String getWebSearchUrl() {
        return settings.getWebSearchUrl();
    }

    /** 更新并持久化模型配置；apiKey 留空时沿用已保存的 Key（除非 clearApiKey=true） */
    public synchronized Map<String, Object> update(Map<String, Object> body) {
        Map<String, Object> req = body == null ? Map.of() : body;
        Settings next = settings.copy();
        if (req.containsKey("offline")) {
            boolean offline = bool(req.get("offline"));
            next.setMock(offline);
        } else if (req.containsKey("mock")) {
            next.setMock(bool(req.get("mock")));
        }
        if (req.containsKey("provider")) {
            String p = str(req.get("provider")).trim().toLowerCase(Locale.ROOT);
            if (p.length() > 32 || (!p.isEmpty() && !p.matches("^[a-z0-9_-]+$"))) {
                throw new IllegalArgumentException("provider must contain only lowercase letters, digits, underscore or hyphen");
            }
            next.setProvider(p);
        }
        if (req.containsKey("baseUrl")) {
            String v = str(req.get("baseUrl")).trim();
            if (!v.isEmpty()) next.setBaseUrl(normalizeBaseUrl(v));
        }
        if (req.containsKey("model")) {
            String v = str(req.get("model")).trim();
            if (!v.isEmpty()) next.setModel(v);
        }
        if (req.containsKey("clearApiKey") && bool(req.get("clearApiKey"))) {
            next.setApiKey("");
        }
        if (req.containsKey("apiKey")) {
            String key = str(req.get("apiKey")).trim();
            if (!key.isEmpty()) next.setApiKey(key);
        }
        if (req.containsKey("timeoutSeconds")) next.setTimeoutSeconds(clampInt(req.get("timeoutSeconds"), 5, 300, next.getTimeoutSeconds()));
        if (req.containsKey("temperature")) next.setTemperature(clampDouble(req.get("temperature"), 0.0, 2.0, next.getTemperature()));
        if (req.containsKey("maxTokens")) next.setMaxTokens(clampInt(req.get("maxTokens"), 256, 65536, next.getMaxTokens()));
        if (req.containsKey("effort")) next.setEffort(str(req.get("effort")).trim());
        if (req.containsKey("webSearchEnabled")) next.setWebSearchEnabled(bool(req.get("webSearchEnabled")));
        if (req.containsKey("webSearchUrl")) {
            String v = str(req.get("webSearchUrl")).trim();
            if (!v.isEmpty()) {
                if (!v.matches("^https?://.+") || !v.contains("{query}")) {
                    throw new IllegalArgumentException("Web search URL must start with http(s):// and contain {query}");
                }
                next.setWebSearchUrl(v);
            }
        }
        if (req.containsKey("editorProfileEnabled")) next.setEditorProfileEnabled(bool(req.get("editorProfileEnabled")));
        if (req.containsKey("editorModel")) next.setEditorModel(str(req.get("editorModel")).trim());
        if (req.containsKey("editorEffort")) {
            String e = str(req.get("editorEffort")).trim().toLowerCase();
            if (!List.of("", "low", "medium", "high", "max").contains(e)) {
                throw new IllegalArgumentException("editorEffort must be one of: low, medium, high, max (or empty to inherit)");
            }
            next.setEditorEffort(e);
        }
        if (req.containsKey("editorTemperature")) next.setEditorTemperature(clampDouble(req.get("editorTemperature"), 0.0, 2.0, next.getEditorTemperature()));
        if (req.containsKey("editorMaxTokens")) next.setEditorMaxTokens(clampInt(req.get("editorMaxTokens"), 256, 65536, next.getEditorMaxTokens()));
        if (req.containsKey("characterMaxTokens")) next.setCharacterMaxTokens(clampInt(req.get("characterMaxTokens"), 0, 65536, next.getCharacterMaxTokens()));
        if (req.containsKey("factsMaxTokens")) next.setFactsMaxTokens(clampInt(req.get("factsMaxTokens"), 0, 131072, next.getFactsMaxTokens()));
        if (req.containsKey("narrativeMaxTokens")) next.setNarrativeMaxTokens(clampInt(req.get("narrativeMaxTokens"), 0, 131072, next.getNarrativeMaxTokens()));
        if (req.containsKey("recorderMaxTokens")) next.setRecorderMaxTokens(clampInt(req.get("recorderMaxTokens"), 0, 131072, next.getRecorderMaxTokens()));
        if (req.containsKey("reviewerMaxTokens")) next.setReviewerMaxTokens(clampInt(req.get("reviewerMaxTokens"), 0, 131072, next.getReviewerMaxTokens()));
        if (!req.containsKey("offline") && !req.containsKey("mock") && req.containsKey("apiKey") && !str(req.get("apiKey")).trim().isEmpty()) {
            // 填了 API Key 通常意味着启用真实模型
            next.setMock(false);
        }
        String base = normalizeBaseUrl(next.getBaseUrl());
        if (base.isBlank()) throw new IllegalArgumentException("Base URL is required");
        if (!base.matches("^https?://.+")) throw new IllegalArgumentException("Base URL must start with http:// or https://");
        if (next.getModel() == null || next.getModel().isBlank()) throw new IllegalArgumentException("Model name is required");
        if (!next.isMock() && blank(next.getApiKey()) && !isLocalBaseUrl(next.getBaseUrl())) {
            throw new IllegalArgumentException("API key is required when offline mock mode is disabled (unless Base URL is a local endpoint)");
        }
        next.setBaseUrl(base);
        persist(next);
        settings = next.copy();
        holders.clear();
        log.info("模型配置已更新：mode={}，provider={}，baseUrl={}，model={}，hasApiKey={}",
                useRealModel() ? "openai-compatible" : "mock", settings.getProvider(),
                LogRedactor.redact(settings.getBaseUrl()), settings.getModel(), !blank(settings.getApiKey()));
        return publicView();
    }

    public boolean supportsNativeTools() {
        return useRealModel();
    }

    public LlmToolChatResult chatWithTools(String systemPrompt, List<LlmMessage> history,
                                           List<ToolSpecification> tools, String purpose) {
        Settings s = effective(settings, purpose);
        Holder h = holderFor(s, purpose);
        if (!useReal(s)) {
            throw new UnsupportedOperationException("Native tool calling requires a real model");
        }
        return h.real().chatWithTools(systemPrompt, history, tools, null);
    }

    public String chat(String systemPrompt, String userPrompt) {
        return chatDetailed(systemPrompt, userPrompt).content();
    }

    public LlmResult chatDetailed(String systemPrompt, String userPrompt) {
        return chatDetailed(systemPrompt, userPrompt, null);
    }

    public LlmResult chatDetailed(String systemPrompt, String userPrompt, String purpose) {
        Settings s = effective(settings, purpose);
        Holder h = holderFor(s, purpose);
        if (!useReal(s)) {
            return new LlmResult(h.mock().chat(systemPrompt, userPrompt), 0, 0);
        }
        return h.real().chatDetailed(systemPrompt, userPrompt);
    }

    public LlmResult chatStream(String systemPrompt, String userPrompt, String purpose, Consumer<String> onToken) {
        Settings s = effective(settings, purpose);
        Holder h = holderFor(s, purpose);
        if (!useReal(s)) {
            LlmResult r = new LlmResult(h.mock().chat(systemPrompt, userPrompt), 0, 0);
            if (onToken != null && r.content() != null && !r.content().isEmpty()) onToken.accept(r.content());
            return r;
        }
        return h.real().chatStream(systemPrompt, userPrompt, null, onToken);
    }

    /** 剧本创作/编辑调用可启用独立参数覆盖（模型/effort/温度/最大输出）；游戏回合仍用主配置 */
    Settings effective(Settings base, String purpose) {
        if (!"editor".equalsIgnoreCase(purpose) || !base.isEditorProfileEnabled()) return base;
        Settings s = base.copy();
        if (!blank(base.getEditorModel())) s.setModel(base.getEditorModel().trim());
        if (!blank(base.getEditorEffort())) s.setEffort(base.getEditorEffort().trim());
        s.setTemperature(clampDouble(base.getEditorTemperature(), 0.0, 2.0, base.getTemperature()));
        s.setMaxTokens(clampInt(base.getEditorMaxTokens(), 256, 65536, base.getMaxTokens()));
        return s;
    }

    private Holder holderFor(Settings s, String purpose) {
        String key = "editor".equalsIgnoreCase(purpose) ? "editor" : "default";
        Holder h = holders.get(key);
        if (h != null && h.settings().sameAs(s)) return h;
        synchronized (this) {
            h = holders.get(key);
            if (h != null && h.settings().sameAs(s)) return h;
            OpenAiLlmService real = new OpenAiLlmService(om, s.getBaseUrl(), s.getApiKey(), s.getModel(),
                    s.getTimeoutSeconds(), s.isJsonMode(), s.getEffort(), s.getTemperature(), s.getMaxTokens());
            MockLlmService mock = new MockLlmService(om);
            h = new Holder(s.copy(), real, mock);
            holders.put(key, h);
            return h;
        }
    }

    private Settings load(Settings base) {
        Settings out = base.copy();
        Path file = Path.of(settingsFile).toAbsolutePath().normalize();
        if (!Files.isRegularFile(file)) return out;
        try {
            JsonNode root = om.readTree(file.toFile());
            if (root == null || !root.isObject()) return out;
            if (root.has("mock")) out.setMock(root.path("mock").asBoolean(base.isMock()));
            if (root.hasNonNull("provider")) out.setProvider(root.path("provider").asText(""));
            if (root.hasNonNull("baseUrl") && !root.path("baseUrl").asText("").isBlank()) out.setBaseUrl(normalizeBaseUrl(root.path("baseUrl").asText()));
            if (root.hasNonNull("apiKey")) out.setApiKey(root.path("apiKey").asText(""));
            if (root.hasNonNull("model") && !root.path("model").asText("").isBlank()) out.setModel(root.path("model").asText(""));
            if (root.has("timeoutSeconds")) out.setTimeoutSeconds(clampInt(root.path("timeoutSeconds").asInt(base.getTimeoutSeconds()), 5, 300, base.getTimeoutSeconds()));
            if (root.has("jsonMode")) out.setJsonMode(root.path("jsonMode").asBoolean(base.isJsonMode()));
            if (root.hasNonNull("effort")) out.setEffort(root.path("effort").asText(""));
            if (root.has("temperature")) out.setTemperature(clampDouble(root.path("temperature").asDouble(base.getTemperature()), 0.0, 2.0, base.getTemperature()));
            if (root.has("maxTokens")) out.setMaxTokens(clampInt(root.path("maxTokens").asInt(base.getMaxTokens()), 256, 65536, base.getMaxTokens()));
            if (root.has("webSearchEnabled")) out.setWebSearchEnabled(root.path("webSearchEnabled").asBoolean(base.isWebSearchEnabled()));
            if (root.hasNonNull("webSearchUrl") && !root.path("webSearchUrl").asText("").isBlank()) out.setWebSearchUrl(root.path("webSearchUrl").asText());
            if (root.has("editorProfileEnabled")) out.setEditorProfileEnabled(root.path("editorProfileEnabled").asBoolean(base.isEditorProfileEnabled()));
            if (root.hasNonNull("editorModel")) out.setEditorModel(root.path("editorModel").asText(""));
            if (root.hasNonNull("editorEffort")) out.setEditorEffort(root.path("editorEffort").asText(""));
            if (root.has("editorTemperature")) out.setEditorTemperature(clampDouble(root.path("editorTemperature").asDouble(base.getEditorTemperature()), 0.0, 2.0, base.getEditorTemperature()));
            if (root.has("editorMaxTokens")) out.setEditorMaxTokens(clampInt(root.path("editorMaxTokens").asInt(base.getEditorMaxTokens()), 256, 65536, base.getEditorMaxTokens()));
            if (root.has("characterMaxTokens")) out.setCharacterMaxTokens(clampInt(root.path("characterMaxTokens").asInt(base.getCharacterMaxTokens()), 0, 65536, base.getCharacterMaxTokens()));
            if (root.has("factsMaxTokens")) out.setFactsMaxTokens(clampInt(root.path("factsMaxTokens").asInt(base.getFactsMaxTokens()), 0, 131072, base.getFactsMaxTokens()));
            if (root.has("narrativeMaxTokens")) out.setNarrativeMaxTokens(clampInt(root.path("narrativeMaxTokens").asInt(base.getNarrativeMaxTokens()), 0, 131072, base.getNarrativeMaxTokens()));
            if (root.has("recorderMaxTokens")) out.setRecorderMaxTokens(clampInt(root.path("recorderMaxTokens").asInt(base.getRecorderMaxTokens()), 0, 131072, base.getRecorderMaxTokens()));
            if (root.has("reviewerMaxTokens")) out.setReviewerMaxTokens(clampInt(root.path("reviewerMaxTokens").asInt(base.getReviewerMaxTokens()), 0, 131072, base.getReviewerMaxTokens()));
        } catch (Exception e) {
            log.warn("读取本地模型配置文件失败（将使用 application.yml 默认值）：{}", LogRedactor.redact(e.getMessage()));
        }
        return out;
    }

    private void persist(Settings s) {
        try {
            Path file = Path.of(settingsFile).toAbsolutePath().normalize();
            Files.createDirectories(file.getParent());
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("mock", s.isMock());
            map.put("provider", s.getProvider());
            map.put("baseUrl", s.getBaseUrl());
            map.put("apiKey", s.getApiKey());
            map.put("model", s.getModel());
            map.put("timeoutSeconds", s.getTimeoutSeconds());
            map.put("jsonMode", s.isJsonMode());
            map.put("effort", s.getEffort());
            map.put("temperature", s.getTemperature());
            map.put("maxTokens", s.getMaxTokens());
            map.put("webSearchEnabled", s.isWebSearchEnabled());
            map.put("webSearchUrl", s.getWebSearchUrl());
            map.put("editorProfileEnabled", s.isEditorProfileEnabled());
            map.put("editorModel", s.getEditorModel());
            map.put("editorEffort", s.getEditorEffort());
            map.put("editorTemperature", s.getEditorTemperature());
            map.put("editorMaxTokens", s.getEditorMaxTokens());
            map.put("characterMaxTokens", s.getCharacterMaxTokens());
            map.put("factsMaxTokens", s.getFactsMaxTokens());
            map.put("narrativeMaxTokens", s.getNarrativeMaxTokens());
            map.put("recorderMaxTokens", s.getRecorderMaxTokens());
            map.put("reviewerMaxTokens", s.getReviewerMaxTokens());
            Path tmp = file.resolveSibling("." + file.getFileName() + "." + UUID.randomUUID().toString().substring(0, 8) + ".tmp");
            Files.writeString(tmp, om.writerWithDefaultPrettyPrinter().writeValueAsString(map) + "\n", StandardCharsets.UTF_8);
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to save model settings: " + e.getMessage(), e);
        }
    }

    private static String normalizeBaseUrl(String raw) {
        String s = raw == null ? "" : raw.trim();
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private static String mask(String key) {
        if (key == null || key.isBlank()) return "";
        String k = key.trim();
        if (k.length() <= 8) return "*".repeat(k.length());
        return k.substring(0, 3) + "****" + k.substring(k.length() - 4);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static boolean bool(Object o) {
        if (o instanceof Boolean b) return b;
        return o != null && ("true".equalsIgnoreCase(String.valueOf(o).trim()) || "1".equals(String.valueOf(o).trim())
                || "on".equalsIgnoreCase(String.valueOf(o).trim()));
    }

    private static int clampInt(Object v, int min, int max, int def) {
        int n = def;
        if (v instanceof Number num) n = num.intValue();
        else if (v != null) {
            try { n = Integer.parseInt(String.valueOf(v).trim()); } catch (Exception ignored) { }
        }
        return Math.max(min, Math.min(max, n));
    }

    private static double clampDouble(Object v, double min, double max, double def) {
        double n = def;
        if (v instanceof Number num) n = num.doubleValue();
        else if (v != null) {
            try { n = Double.parseDouble(String.valueOf(v).trim()); } catch (Exception ignored) { }
        }
        return Math.max(min, Math.min(max, n));
    }
}
