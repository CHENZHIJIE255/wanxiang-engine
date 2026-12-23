package com.wanxiang.engine.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.agent.tool.ToolSpecification;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 离线 Mock：按四层提示词（事实/叙事/记录/审校）返回合法 JSON，保证离线可跑 */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "wanxiang.llm.mock", havingValue = "true", matchIfMissing = true)
public class MockLlmService implements LlmService {

    private final ObjectMapper om;

    @Autowired(required = false)
    private LlmRuntimeConfig runtimeConfig;

    @Override
    public LlmResult chatDetailed(String systemPrompt, String userPrompt) {
        return chatDetailed(systemPrompt, userPrompt, null);
    }

    @Override
    public LlmResult chatDetailed(String systemPrompt, String userPrompt, String purpose) {
        if (runtimeConfig != null) return runtimeConfig.chatDetailed(systemPrompt, userPrompt, purpose);
        return new LlmResult(chat(systemPrompt, userPrompt), 0, 0);
    }

    @Override
    public boolean supportsNativeTools() {
        return runtimeConfig != null && runtimeConfig.useRealModel();
    }

    @Override
    public LlmToolChatResult chatWithTools(String systemPrompt, List<LlmMessage> messages,
                                           List<ToolSpecification> tools, String purpose) {
        if (runtimeConfig != null && runtimeConfig.useRealModel()) {
            return runtimeConfig.chatWithTools(systemPrompt, messages, tools, purpose);
        }
        throw new UnsupportedOperationException("Native tool calling requires a real model");
    }

    @Override
    public LlmResult chatStream(String systemPrompt, String userPrompt, String purpose,
                                java.util.function.Consumer<String> onToken) {
        if (runtimeConfig != null) return runtimeConfig.chatStream(systemPrompt, userPrompt, purpose, onToken);
        return LlmService.super.chatStream(systemPrompt, userPrompt, purpose, onToken);
    }

    @Override
    public String chat(String systemPrompt, String userPrompt) {
        // 引导页配置真实模型后，即使启动时是 mock=true 也立即切换为真实调用
        if (runtimeConfig != null) {
            return runtimeConfig.chat(systemPrompt, userPrompt);
        }
        String sp = systemPrompt == null ? "" : systemPrompt;
        String up = userPrompt == null ? "" : userPrompt;
        try {
            // 自定义角色卡写作助手：离线 Mock 返回一张合法的最小草稿，真实生成需配置模型
            if (sp.contains("WANXIANG_CARD_ASSISTANT")) return cardAssistantResponse(sp.contains("自定义角色卡写作助手"));
            // 编辑器 Agent：离线 Mock 只返回说明文本（JSON 协议），真实生成需配置 LLM_MOCK=false
            if (sp.contains("WANXIANG_EDITOR_AGENT")) {
                return om.writeValueAsString(Map.of(
                        "type", "final",
                        "message", "（离线 Mock 模式）已收到需求。当前模型为离线 Mock，不会自动改写草稿；"
                                + "可以在剧本门户点击「API 设置」填写 API Key，或在 config/application.yml 配置真实模型。"));
            }
            // 审校 prompt 里也会提到“角色 Agent / Character Agent”，必须先按审校员身份判断，避免误路由到角色 Agent 分支
            if (sp.contains("事实层 GM") || sp.contains("Facts-layer GM")) return factsResponse(up);
            if (sp.contains("审校员") || sp.contains("You are the reviewer")) return "{\"pass\":true}";
            if (sp.contains("叙事层") || sp.contains("Narrative Layer")) return narrativeResponse(up);
            if (sp.contains("状态记录员") || sp.contains("State Recorder")) return "{\"time\":\"+10m\"}";
            if (sp.contains("角色 Agent") || sp.contains("Character Agent")) return "{\"actor\":\"\",\"speech\":\"（离线模拟）我先听你说。\",\"action\":\"按自己的身份谨慎回应\",\"relations\":[]}";
            if (sp.contains("摘要") || sp.contains("前情提要") || sp.contains("Summarize")) return "{\"summary\":\"（离线模拟）剧情继续推进。\"}";
            return "{}";
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private String cardAssistantResponse(boolean zh) throws Exception {
        Map<String, Object> card = new LinkedHashMap<>();
        String name = zh ? "模拟角色" : "Mock Character";
        card.put("name", name);
        card.put("publicName", name);
        card.put("trueName", name);
        card.put("trueIdentity", zh ? "冒险者" : "Adventurer");
        card.put("role", zh ? "冒险者" : "Adventurer");
        card.put("regionId", "");
        card.put("aliases", List.of(name));
        card.put("gender", "");
        card.put("age", "");
        card.put("appearance", "");
        card.put("persona", zh ? "（离线 Mock 草稿）请配置真实模型后再生成，或直接手工填写角色卡。" : "(Offline mock draft) Configure a real model before generating, or edit this form manually.");
        card.put("examples", "");
        card.put("abilities", List.of(zh ? "观察" : "Observation"));
        card.put("items", List.of(Map.of("name", zh ? "随身物品" : "Personal item", "count", 1, "worldItem", "")));
        card.put("ultimateGoal", "");
        card.put("ultimateWeight", 100);
        card.put("arcGoal", "");
        card.put("arcWeight", 90);
        card.put("currentGoal", zh ? "探索周围环境" : "Explore the surroundings");
        card.put("currentWeight", 50);
        card.put("constraints", List.of());
        card.put("stats", Map.of("hp", 100, "stability", 100));
        card.put("secrets", List.of());
        card.put("beliefs", List.of());
        card.put("relations", List.of());
        card.put("coverName", "");
        card.put("coverJob", "");
        card.put("coverLanguage", "");
        card.put("coverDocuments", List.of());
        return om.writeValueAsString(card);
    }

    private String factsResponse(String userPrompt) throws Exception {
        Matcher m = Pattern.compile("一律指「([^」]*)」（([A-Za-z0-9_]+)）").matcher(userPrompt);
        if (!m.find()) {
            m = Pattern.compile("【([^】]+)的档案】\\s*\\n- 姓名：[^（\\n]+（([^）]+)）").matcher(userPrompt);
        }
        if (!m.find()) {
            m = Pattern.compile("主角「([^」]*)」（([A-Za-z0-9_]+)）").matcher(userPrompt);
            if (!m.find()) throw new IllegalStateException("MockLlmService could not resolve the acting character");
        }
        String playerName = m.group(1);
        String playerId = m.group(2);
        String input = extract(userPrompt, "【" + playerName + "的行动】", "\n【提示】");
        if (input == null) input = extract(userPrompt, "【玩家】", "\n【提示】");
        if (input == null) input = "";
        String brief = input.length() > 40 ? input.substring(0, 40) : input;

        Map<String, Object> fact = new LinkedHashMap<>();
        fact.put("actor", playerId);
        if (!playerName.isBlank()) fact.put("name", playerName);
        fact.put("did", playerName.isBlank() ? "依自己的判断行动" : "按" + playerName + "的指示行动");
        fact.put("result", brief.isBlank() ? "行动完成" : "响应：" + brief);
        fact.put("visible", "full");
        fact.put("player_sees", "");
        fact.put("perceived_by", List.of(playerId));

        Map<String, Object> deltas = new LinkedHashMap<>();
        deltas.put("time", "+10m");
        deltas.put("advance", false);
        deltas.put("newEvents", List.of(Map.of(
                "summary", (playerName.isBlank() ? "" : playerName) + "行动：" + brief,
                "witnessed_by", List.of(playerId))));

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("facts", List.of(fact));
        root.put("deltas", deltas);
        return om.writeValueAsString(root);
    }

    private String narrativeResponse(String userPrompt) throws Exception {
        String input = "";
        Matcher m = Pattern.compile("【([^】]+)的行动】([^\\n]*)").matcher(userPrompt);
        while (m.find()) input = m.group(2).trim();
        if (input.isBlank()) {
            String fallback = extract(userPrompt, "【玩家输入】", null);
            if (fallback != null) input = fallback;
        }
        if (input.length() > 60) input = input.substring(0, 60);
        String narration = "（离线模拟）你依自己的判断行动：你选择了：" + input + "。\n远处传来马蹄声和发动机的低鸣，雪还在下。";
        if (narration.length() > 600) narration = narration.substring(0, 600);
        List<Map<String, String>> options = List.of(
                Map.of("kind", "push", "text", "顺势推进当前目标"),
                Map.of("kind", "investigate", "text", "先观察周围动静"),
                Map.of("kind", "talk", "text", "找身边人问一句"),
                Map.of("kind", "risk", "text", "冒险抢先一步行动"));
        return om.writeValueAsString(Map.of("narration", narration, "options", options));
    }

    private String extract(String s, String start, String end) {
        int i = s.indexOf(start);
        if (i < 0) return null;
        i += start.length();
        int j = end == null ? s.length() : s.indexOf(end, i);
        if (j < 0) j = s.length();
        return s.substring(i, j).trim();
    }
}
