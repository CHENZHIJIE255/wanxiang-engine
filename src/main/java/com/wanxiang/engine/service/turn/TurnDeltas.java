package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 合并各层 deltas 与解析时间增量 */
final class TurnDeltas {

    private static final Pattern NUM = Pattern.compile("(\\d+)");

    private TurnDeltas() {}

    /** 合并 deltas：事实层（state）优先，缺失/空值才用叙事层（story）的 */
    static JsonNode merge(ObjectMapper om, JsonNode story, JsonNode state) {
        ObjectNode out = om.createObjectNode();
        if (story != null && story.isObject()) {
            story.fields().forEachRemaining(e -> out.set(e.getKey(), e.getValue()));
        }
        boolean advanceRequested = story != null && story.path("advance").asBoolean(false);
        if (state != null && state.isObject()) {
            for (java.util.Iterator<java.util.Map.Entry<String, JsonNode>> it = state.fields(); it.hasNext(); ) {
                java.util.Map.Entry<String, JsonNode> e = it.next();
                JsonNode v = e.getValue();
                if ("advance".equals(e.getKey())) {
                    advanceRequested = advanceRequested || (v != null && v.asBoolean(false));
                    continue;
                }
                boolean empty = v == null || v.isNull()
                        || (v.isTextual() && v.asText().isBlank())
                        || (v.isArray() && v.isEmpty())
                        || (v.isObject() && v.isEmpty());
                if (!empty) out.set(e.getKey(), v);
            }
        }
        // advance 是“是否完成当前节点目标”：事实层与记录员任一方明确 true 即算完成，避免事实层习惯性 false 覆盖记录员的 true
        if (advanceRequested || (state != null && state.has("advance"))) out.put("advance", advanceRequested);
        return out;
    }

    /** 审校员可以纠正的全部 deltas 字段（与事实层/记录员合并后的字段一致） */
    static final java.util.Set<String> REVIEW_EDITABLE_FIELDS = new java.util.LinkedHashSet<>(java.util.List.of(
            "time", "location", "advance", "npc_status", "party_status", "items", "flags", "affinity",
            "memory_notes", "belief_updates", "new_actors", "new_facts", "intents", "intent_updates", "newEvents",
            "actor_locations", "side_quests", "gates", "scheduled_events"));

    /**
     * 应用审校员的 deltas_patch：只接受白名单字段；对象字段按键合并（null 删除键），数组/标量整体替换。
     * 其余字段（如 _agent_audit）保持原样。
     */
    static ObjectNode applyReviewerPatch(ObjectMapper om, JsonNode deltas, JsonNode patch) {
        ObjectNode out = deltas != null && deltas.isObject()
                ? ((ObjectNode) deltas).deepCopy() : om.createObjectNode();
        if (patch == null || !patch.isObject()) return out;
        patch.fields().forEachRemaining(e -> {
            String key = e.getKey();
            if (!REVIEW_EDITABLE_FIELDS.contains(key)) return;
            JsonNode v = e.getValue();
            if (v == null || v.isNull()) { out.remove(key); return; }
            if (v.isObject() && out.path(key).isObject()) {
                ObjectNode target = (ObjectNode) out.get(key);
                v.fields().forEachRemaining(pe -> {
                    if (pe.getValue() == null || pe.getValue().isNull()) target.remove(pe.getKey());
                    else target.set(pe.getKey(), pe.getValue().deepCopy());
                });
            } else {
                out.set(key, v.deepCopy());
            }
        });
        return out;
    }

    /** 支持 +15m / 15分钟 / +1h / 2小时 / 1天 */
    static int parseMinutes(String s) {
        if (s == null) return 10;
        String t = s.trim().toLowerCase();
        Matcher m = NUM.matcher(t);
        if (!m.find()) return 10;
        int n = Integer.parseInt(m.group(1));
        if (n <= 0) return 10;
        if (t.contains("天") || t.contains("d")) return Math.min(n * 1440, 1440);
        if (t.contains("h") || t.contains("小时") || t.contains("時")) return Math.min(n * 60, 720);
        return Math.min(n, 720);
    }
}
