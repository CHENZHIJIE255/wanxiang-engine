package com.wanxiang.engine.service.turn;

import com.wanxiang.engine.ai.LlmRuntimeConfig;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.support.LogRedactor;

/** 回合各阶段共用的轻量辅助：主角名解析与模型日志脱敏。 */
final class TurnSupport {

    private TurnSupport() {
    }

    static String protagonistName(SaveState st, ActorReader actorReader) {
        return protagonistName(st, actorReader, "");
    }

    /** fallback 用于保留调用方原有行为：角色缺失时回退到指定文本（通常为空串或角色 id）。 */
    static String protagonistName(SaveState st, ActorReader actorReader, String fallback) {
        String defaultName = fallback == null ? "" : fallback;
        if (st == null || st.getPlayerId() == null) return defaultName;
        return actorReader.find(st.getPlayerId()).map(ActorView::name).orElse(defaultName);
    }

    static String redactForLog(String text, LlmRuntimeConfig llmRuntimeConfig) {
        String key = null;
        try {
            LlmRuntimeConfig.Settings settings = llmRuntimeConfig == null ? null : llmRuntimeConfig.current();
            key = settings == null ? null : settings.getApiKey();
        } catch (Exception ignored) {
            // best-effort：取不到 API key 时仍使用通用脱敏规则
        }
        return LogRedactor.redact(text, key);
    }
}
