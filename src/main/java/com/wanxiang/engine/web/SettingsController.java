package com.wanxiang.engine.web;

import com.wanxiang.engine.ai.LlmResult;
import com.wanxiang.engine.ai.LlmRuntimeConfig;
import com.wanxiang.engine.service.LocalLogService;
import com.wanxiang.engine.support.LogRedactor;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 模型 API 设置 / 新手引导页接口：
 * - 查看当前模型配置（API Key 只返回是否已填与脱敏值）；
 * - 保存 API Key / Base URL / Model / 离线开关，立即生效并写入本地 config/llm-settings.json；
 * - 测试当前模型连接。
 */
@RestController
@RequestMapping("/api/settings")
@RequiredArgsConstructor
public class SettingsController {

    private final LlmRuntimeConfig llmRuntimeConfig;
    private final LocalLogService localLog;

    @GetMapping("/llm")
    public Map<String, Object> getLlm() {
        return llmRuntimeConfig.publicView();
    }

    @GetMapping("/llm/presets")
    public Map<String, Object> getLlmPresets() {
        return Map.of("presets", LlmRuntimeConfig.providerPresets());
    }

    @PostMapping("/llm")
    public Map<String, Object> saveLlm(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> view = llmRuntimeConfig.update(body);
        Map<String, Object> ctx = new LinkedHashMap<>();
        ctx.put("configured", view.get("configured"));
        ctx.put("baseUrl", LogRedactor.redact(view.get("baseUrl") == null ? "" : String.valueOf(view.get("baseUrl"))));
        ctx.put("model", view.get("model"));
        ctx.put("hasApiKey", view.get("hasApiKey"));
        localLog.activity("settings", "save_llm", ctx);
        return view;
    }

    @PostMapping("/llm/test")
    public Map<String, Object> testLlm() {
        Map<String, Object> view = llmRuntimeConfig.publicView();
        Map<String, Object> out = new LinkedHashMap<>();
        if (!Boolean.TRUE.equals(view.get("useRealModel"))) {
            out.put("ok", false);
            out.put("error", "Offline mock mode is enabled or API key is not configured; save a real API key first");
            return out;
        }
        long t0 = System.nanoTime();
        try {
            LlmResult res = llmRuntimeConfig.chatDetailed(
                    "You are a connectivity test. Reply with a short JSON object.",
                    "Reply with JSON {\"ok\":true} only.");
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            String content = res.content() == null ? "" : res.content().trim();
            out.put("ok", true);
            out.put("model", view.get("model"));
            out.put("reply", content.length() > 300 ? content.substring(0, 300) + "…" : content);
            out.put("elapsedMs", ms);
        } catch (Exception e) {
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            out.put("ok", false);
            out.put("error", e.getMessage() == null ? e.getClass().getSimpleName() : LogRedactor.redact(e.getMessage()));
            out.put("elapsedMs", ms);
        }
        return out;
    }
}
