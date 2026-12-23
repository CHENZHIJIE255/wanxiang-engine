package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.entity.Control;
import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 防卡死守卫：
 * - 记录连续重复的玩家行动与同一 NPC 的连续拒绝/阻挡；
 * - 达到阈值后在下一回合的 GM / 叙事 / 审校上下文中注入 [ANTI-STALL] 指令，
 *   要求必须给出新进展、部分成功、替代路径或明确失败出口，禁止继续追加无解前置条件。
 */
@Service
@RequiredArgsConstructor
public class StallGuardService {

    private static final List<String> REFUSAL_MARKERS = List.of(
            PromptLabels.get("stall_guard.001"), PromptLabels.get("stall_guard.002"), PromptLabels.get("stall_guard.003"), PromptLabels.get("stall_guard.004"), PromptLabels.get("stall_guard.005"), PromptLabels.get("stall_guard.006"), PromptLabels.get("stall_guard.007"), PromptLabels.get("stall_guard.008"), PromptLabels.get("stall_guard.009"),
            PromptLabels.get("stall_guard.010"), PromptLabels.get("stall_guard.011"), PromptLabels.get("stall_guard.012"), PromptLabels.get("stall_guard.013"), PromptLabels.get("stall_guard.014"), PromptLabels.get("stall_guard.015"), PromptLabels.get("stall_guard.016"), PromptLabels.get("stall_guard.017"),
            PromptLabels.get("stall_guard.018"), PromptLabels.get("stall_guard.019"), PromptLabels.get("stall_guard.020"), PromptLabels.get("stall_guard.021"), PromptLabels.get("stall_guard.022"), PromptLabels.get("stall_guard.023"), PromptLabels.get("stall_guard.024"), PromptLabels.get("stall_guard.025"),
            "refused", "refuse", "denied", "deny", "blocked", "blocking", "not allowed",
            "did not open", "didn't open", "not open", "won't hand", "will not hand", "held the ledger");

    private final ActorReader actorReader;

    /** 回合结束时调用：根据本回合玩家输入与事实层结果更新卡死计数 */
    public void recordTurn(SaveState st, String input, String narration, JsonNode facts, JsonNode deltas) {
        if (st == null) return;
        Map<String, Object> guard = new LinkedHashMap<>();
        if (st.getData().get("stallGuard") instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (e.getKey() != null) guard.put(String.valueOf(e.getKey()), e.getValue());
            }
        }
        String inputKey = normalizeInput(input);
        int repeat = 0;
        if (!inputKey.isBlank()) {
            if (inputKey.equals(str(guard.get("lastInputKey")))) {
                repeat = num(guard.get("repeatInputCount"), 0) + 1;
            } else {
                repeat = 1;
            }
        }
        ActorView blocked = detectBlockedActor(st, facts);
        int streak;
        if (blocked != null) {
            String prevId = str(guard.get("lastBlockedActorId"));
            streak = blocked.id().equals(prevId) ? num(guard.get("blockedStreak"), 0) + 1 : 1;
            guard.put("lastBlockedActorId", blocked.id());
            guard.put("lastBlockedActorName", blocked.name() == null ? "" : blocked.name());
        } else {
            streak = 0;
            guard.put("lastBlockedActorId", "");
            guard.put("lastBlockedActorName", "");
        }
        guard.put("blockedStreak", streak);
        guard.put("lastInputKey", inputKey);
        guard.put("repeatInputCount", repeat);
        guard.put("lastTurn", StateData.turnNo(st));
        st.getData().put("stallGuard", guard);
    }

    /** 是否处于卡死/重复状态 */
    public boolean isActive(SaveState st) {
        Map<?, ?> guard = st != null && st.getData().get("stallGuard") instanceof Map<?, ?> m ? m : Map.of();
        return num(guard.get("blockedStreak"), 0) >= 2 || num(guard.get("repeatInputCount"), 0) >= 2;
    }

    /** 注入事实层 / 叙事层上下文的防卡死指令；未触发时返回空串 */
    public String directive(SaveState st) {
        if (!isActive(st)) return "";
        Map<?, ?> guard = st.getData().get("stallGuard") instanceof Map<?, ?> m ? m : Map.of();
        int streak = num(guard.get("blockedStreak"), 0);
        int repeat = num(guard.get("repeatInputCount"), 0);
        String actor = str(guard.get("lastBlockedActorName"));
        StringBuilder sb = new StringBuilder(PromptLabels.get("stall_guard.026"));
        boolean wrote = false;
        if (streak >= 2) {
            sb.append(PromptLabels.get("stall_guard.027")).append(actor.isBlank() ? PromptLabels.get("stall_guard.028") : actor).append(PromptLabels.get("stall_guard.029"))
                    .append(streak).append(PromptLabels.get("stall_guard.030"));
            wrote = true;
        }
        if (repeat >= 2) {
            if (wrote) sb.append(PromptLabels.get("stall_guard.031"));
            sb.append(PromptLabels.get("stall_guard.032")).append(repeat).append(PromptLabels.get("stall_guard.033"));
            wrote = true;
        }
        sb.append(PromptLabels.get("stall_guard.034"));
        sb.append(PromptLabels.get("stall_guard.035"));
        sb.append(PromptLabels.get("stall_guard.036"));
        sb.append(PromptLabels.get("stall_guard.037"));
        return sb.toString();
    }

    /** 审校层专用指令（在防卡死指令上追加判定要求） */
    public String reviewDirective(SaveState st) {
        String d = directive(st);
        if (d.isBlank()) return "";
        return d + PromptLabels.get("stall_guard.038");
    }

    private ActorView detectBlockedActor(SaveState st, JsonNode facts) {
        if (facts == null || !facts.isArray()) return null;
        String playerId = st.getPlayerId();
        for (JsonNode f : facts) {
            if (f == null || !f.isObject()) continue;
            String actorKey = f.path("actor").asText("").trim();
            if (actorKey.isBlank()) continue;
            ActorView a = actorReader.find(actorKey).orElse(null);
            if (a == null) continue;
            if (a.id().equals(playerId) || a.control() == Control.PLAYER) continue;
            String text = f.path("did").asText("") + " " + f.path("result").asText("")
                    + " " + f.path("player_sees").asText("");
            if (containsRefusal(text)) return a;
        }
        return null;
    }

    private boolean containsRefusal(String text) {
        if (text == null || text.isBlank()) return false;
        String lower = text.toLowerCase(Locale.ROOT);
        for (String marker : REFUSAL_MARKERS) {
            if (text.contains(marker) || lower.contains(marker)) return true;
        }
        return false;
    }

    private static String normalizeInput(String input) {
        if (input == null) return "";
        String s = input.toLowerCase(Locale.ROOT)
                .replaceAll(PromptLabels.get("stall_guard.039"), "");
        return s.length() > 160 ? s.substring(0, 160) : s;
    }

    private static int num(Object v, int def) {
        if (v instanceof Number n) return n.intValue();
        if (v != null) {
            try { return Integer.parseInt(String.valueOf(v).trim()); } catch (Exception ignored) { }
        }
        return def;
    }

    private static String str(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }
}
