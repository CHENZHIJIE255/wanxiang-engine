package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.SaveStateData;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 支线/门禁条件解析、可解性校验、条件满足判断与结果物品/标记清洗。 */
@Service
@RequiredArgsConstructor
class SideQuestConditionEvaluator {

    private final ActorReader actorReader;

    Map<String, Object> parseCondition(JsonNode c, List<ActorView> regions) {
        if (c == null || !c.isObject()) return null;
        String type = c.path("type").asText("").trim().toLowerCase(Locale.ROOT);
        String value = c.path("value").asText("").trim();
        if (value.isBlank() || value.length() > 120) return null;
        if (!List.of("flag", "item", "location", "region").contains(type)) return null;
        if ("region".equals(type)) {
            String rid = resolveRegionId(regions, value);
            if (rid.isBlank()) return null;
            value = rid;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("type", type);
        out.put("value", value);
        return out;
    }

    boolean conditionGroundable(SaveState st, Map<String, Object> condition, JsonNode deltas) {
        String type = String.valueOf(condition.get("type"));
        String value = String.valueOf(condition.get("value"));
        if ("region".equals(type)) return !value.isBlank();
        if ("item".equals(type)) {
            if (hasItem(st, value)) return true;
            if (characterHasItem(value)) return true;
            // 本回合刚获得/给出的物品也可作为条件（但仅限实际 items delta 中出现的名字）
            if (deltas != null) {
                for (JsonNode it : deltas.path("items")) {
                    String n = it.isObject() ? it.path("name").asText("") : it.asText("");
                    if (value.equals(n == null ? "" : n.trim()) && (it.isObject() ? it.path("count").asInt(1) : 1) > 0) return true;
                }
            }
            return false;
        }
        return true;
    }

    private boolean characterHasItem(String name) {
        if (name == null || name.isBlank()) return false;
        for (ActorView a : actorReader.allIndividuals()) {
            if (a.kind() != ActorKind.INDIVIDUAL) continue;
            if (a.data().itemNames().contains(name)) return true;
        }
        return false;
    }

    boolean conditionMet(SaveState st, Map<String, Object> condition) {
        if (st == null || condition == null) return false;
        String type = String.valueOf(condition.get("type"));
        String value = String.valueOf(condition.get("value"));
        switch (type) {
            case "flag": {
                Object v = SaveStateData.of(st).flags().get(value);
                return Boolean.TRUE.equals(v) || "true".equalsIgnoreCase(String.valueOf(v));
            }
            case "item":
                return hasItem(st, value);
            case "location": {
                String locStr = SaveStateData.of(st).location();
                if (locStr != null && !locStr.isBlank() && locStr.contains(value)) return true;
                List<ActorView> regions = actorReader.regions();
                return RegionHierarchy.locationMatchesView(st, value, regions);
            }
            case "region": {
                String cur = currentPlayerRegionId(st);
                return !cur.isBlank() && cur.equals(value);
            }
            default:
                return false;
        }
    }

    private String currentPlayerRegionId(SaveState st) {
        List<ActorView> regions = actorReader.regions();
        String locText = SaveStateData.of(st).location();
        if (locText == null) locText = "";
        ActorView cur = RegionHierarchy.resolveBestView(regions, locText, st.getLocationId());
        return cur == null ? "" : cur.id();
    }

    private boolean hasItem(SaveState st, String name) {
        if (st == null || name == null || name.isBlank()) return false;
        for (Map<String, Object> slot : SaveStateData.of(st).inventory()) {
            if (name.equals(String.valueOf(slot.get("name"))) && StateData.num(slot.get("count"), 0) > 0) return true;
        }
        return false;
    }

    private String resolveRegionId(List<ActorView> regions, String raw) {
        if (raw == null || raw.isBlank() || regions == null || regions.isEmpty()) return "";
        String t = raw.trim();
        Map<String, ActorView> map = RegionHierarchy.byViewId(regions);
        if (map.containsKey(t)) return t;
        for (ActorView r : regions) {
            if (r != null && r.name() != null && r.name().trim().equals(t)) return r.id();
        }
        ActorView best = RegionHierarchy.resolveBestView(regions, t, "");
        return best == null ? "" : best.id();
    }

    int currentTotalMinutes(SaveState st) {
        return st.getDay() * 24 * 60 + st.getHour() * 60 + st.getMinute();
    }

    Map<String, Object> sanitizeFlags(JsonNode node) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (node != null && node.isObject()) {
            node.fields().forEachRemaining(e -> {
                String k = e.getKey();
                if (k == null || k.isBlank() || k.length() > 64) return;
                JsonNode v = e.getValue();
                if (v == null || v.isNull()) return;
                if (v.isBoolean()) out.put(k, v.asBoolean());
                else if (v.isTextual() && ("true".equalsIgnoreCase(v.asText()) || "false".equalsIgnoreCase(v.asText()))) {
                    out.put(k, Boolean.parseBoolean(v.asText()));
                }
            });
        }
        return out;
    }

    List<Map<String, Object>> sanitizeItems(JsonNode node) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (node != null && node.isArray()) {
            for (JsonNode n : node) {
                if (!n.isObject() || out.size() >= 5) continue;
                String name = n.path("name").asText("").trim();
                if (name.isBlank()) continue;
                int count = n.path("count").asInt(1);
                if (count <= 0) count = 1;
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", name.length() > 80 ? name.substring(0, 80) : name);
                item.put("count", Math.min(999, count));
                out.add(item);
            }
        }
        return out;
    }

    String conditionText(Map<String, Object> c) {
        String type = String.valueOf(c.get("type"));
        String label = switch (type) {
            case "flag" -> "flag";
            case "item" -> PromptLabels.get("side_quest.031");
            case "location" -> PromptLabels.get("side_quest.032");
            case "region" -> PromptLabels.get("side_quest.033");
            default -> type;
        };
        return label + PromptLabels.get("side_quest.034") + c.get("value");
    }
}
