package com.wanxiang.engine.service.player;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.actor.Belief;
import com.wanxiang.engine.domain.content.TextBlock;
import com.wanxiang.engine.service.store.BeliefStore;
import com.wanxiang.engine.service.store.ScenarioContentStore;
import com.wanxiang.engine.service.state.ActorData;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 主角卡读取视图构建：公开档案、私密卡、信念与关系种子视图。 */
@Component
@RequiredArgsConstructor
public class PlayerCardViewBuilder {

    private final ScenarioContentStore contentStore;
    private final BeliefStore beliefStore;

    Map<String, Object> toView(Actor player, boolean includePrivateCard) {
        Map<String, Object> d = ActorData.of(player).toMapCopy();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("playerId", player.getId());
        m.put("name", player.getName());
        m.put("role", PlayerCardValidationService.str(d, "role", ""));
        m.put("publicName", PlayerCardValidationService.str(d, "publicName", player.getName()));
        m.put("regionId", PlayerCardValidationService.str(d, "regionId", ""));
        m.put("gender", PlayerCardValidationService.str(d, "gender", ""));
        m.put("age", PlayerCardValidationService.str(d, "age", ""));
        m.put("appearance", PlayerCardValidationService.str(d, "appearance", ""));
        m.put("abilities", stringList(d.get("abilities")));
        m.put("items", itemNames(d.get("items")));
        m.put("currentGoal", PlayerCardValidationService.currentGoal(d));
        m.put("constraints", stringList(d.get("constraints")));
        Object coverObj = d.get("cover");
        Map<?, ?> cover = coverObj instanceof Map<?, ?> cm ? cm : Map.of();
        m.put("coverName", cover.get("name") == null ? "" : String.valueOf(cover.get("name")));
        m.put("coverJob", cover.get("job") == null ? "" : String.valueOf(cover.get("job")));
        m.put("coverLanguage", cover.get("language") == null ? "" : String.valueOf(cover.get("language")));
        m.put("coverDocuments", stringList(cover.get("documents")));
        m.put("persona", contentStore.findTextBlockByOwnerIdAndField(player.getId(), "persona")
                .map(TextBlock::getContent).orElse(""));
        if (!includePrivateCard) return m;

        Map<String, Object> secInfo = d.get("secretInfo") instanceof Map<?, ?> sm
                ? toMap(sm) : new LinkedHashMap<>();
        m.put("trueName", PlayerCardValidationService.str(secInfo, "trueName", PlayerCardValidationService.str(d, "trueName", player.getName())));
        m.put("trueIdentity", PlayerCardValidationService.str(secInfo, "trueIdentity", PlayerCardValidationService.str(d, "trueIdentity", PlayerCardValidationService.str(d, "role", ""))));
        m.put("aliases", stringList(d.get("aliases")));
        m.put("examples", contentStore.findTextBlockByOwnerIdAndField(player.getId(), "examples")
                .map(TextBlock::getContent).orElse(""));
        m.put("secrets", listOfMaps(secInfo.get("secrets")));
        m.put("itemsDetailed", itemList(d.get("items")));
        Map<String, Object> stats = d.get("stats") instanceof Map<?, ?> stm
                ? toMap(stm) : new LinkedHashMap<>();
        if (!stats.containsKey("hp")) stats.put("hp", 100);
        if (!stats.containsKey("stability")) stats.put("stability", 100);
        m.put("stats", stats);
        Map<?, ?> motives = d.get("motives") instanceof Map<?, ?> mm ? mm : Map.of();
        Map<?, ?> ultimate = motives.get("ultimate") instanceof Map<?, ?> um ? um : Map.of();
        Map<?, ?> arc = motives.get("arc") instanceof Map<?, ?> am ? am : Map.of();
        Map<?, ?> current = motives.get("current") instanceof Map<?, ?> cm ? cm : Map.of();
        m.put("ultimateGoal", currentText(ultimate));
        m.put("ultimateWeight", numberOrDefault(ultimate.get("weight"), 100));
        m.put("arcGoal", currentText(arc));
        m.put("arcWeight", numberOrDefault(arc.get("weight"), 90));
        m.put("currentGoal", currentText(current));
        m.put("currentWeight", numberOrDefault(current.get("weight"), 50));
        List<Map<String, Object>> beliefs = new ArrayList<>();
        for (Belief b : beliefStore.findByHolderId(player.getId())) {
            Map<String, Object> bm = new LinkedHashMap<>();
            bm.put("text", b.getText());
            bm.put("layer", b.getLayer() == null ? "CURRENT" : b.getLayer().name());
            bm.put("certainty", b.getCertainty());
            bm.put("truthValue", b.getTruthValue() == null ? "UNKNOWN" : b.getTruthValue().name());
            bm.put("source", b.getSource() == null ? "" : b.getSource());
            bm.put("falsifiable", b.isFalsifiable());
            beliefs.add(bm);
        }
        m.put("beliefs", beliefs);
        List<Map<String, Object>> relations = listOfMaps(d.get("relations"));
        List<Map<String, Object>> relationView = new ArrayList<>();
        for (Map<String, Object> r : relations) {
            if (!"seed".equals(String.valueOf(r.get("source"))) && r.get("source") == null) continue;
            Map<String, Object> rv = new LinkedHashMap<>();
            rv.put("subject", r.get("subject") == null ? "" : String.valueOf(r.get("subject")));
            rv.put("knownAs", r.get("knownAs") == null ? "" : String.valueOf(r.get("knownAs")));
            rv.put("knowsIdentity", Boolean.TRUE.equals(r.get("knowsIdentity")) || "true".equalsIgnoreCase(String.valueOf(r.get("knowsIdentity"))));
            rv.put("attitude", r.get("attitude") == null ? "neutral" : String.valueOf(r.get("attitude")));
            rv.put("text", r.get("text") == null ? "" : String.valueOf(r.get("text")));
            rv.put("how", r.get("how") == null ? "" : String.valueOf(r.get("how")));
            relationView.add(rv);
        }
        m.put("relations", relationView);
        return m;
    }

    private static Map<String, Object> toMap(Map<?, ?> src) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (src == null) return out;
        for (Map.Entry<?, ?> e : src.entrySet()) {
            if (e.getKey() != null) out.put(String.valueOf(e.getKey()), e.getValue());
        }
        return out;
    }

    private static List<Map<String, Object>> listOfMaps(Object v) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (v instanceof List<?> l) {
            for (Object o : l) if (o instanceof Map<?, ?> m) out.add(toMap(m));
        }
        return out;
    }

    private static List<Map<String, Object>> itemList(Object v) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (v instanceof List<?> l) {
            for (Object o : l) {
                Map<String, Object> row = new LinkedHashMap<>();
                if (o instanceof Map<?, ?> m) {
                    row.put("name", m.get("name") == null ? "" : String.valueOf(m.get("name")));
                    row.put("count", m.get("count") instanceof Number n ? n.intValue() : 1);
                    row.put("worldItem", m.get("worldItem") == null ? "" : String.valueOf(m.get("worldItem")));
                } else if (o != null) {
                    row.put("name", String.valueOf(o));
                    row.put("count", 1);
                    row.put("worldItem", "");
                }
                out.add(row);
            }
        }
        return out;
    }

    private static String currentText(Map<?, ?> motive) {
        Object t = motive == null ? null : motive.get("text");
        return t == null ? "" : String.valueOf(t);
    }

    private static double numberOrDefault(Object v, double def) {
        return v instanceof Number n ? n.doubleValue() : def;
    }


    private static List<String> stringList(Object v) {
        List<String> out = new ArrayList<>();
        if (v instanceof List<?> l) for (Object o : l) if (o != null) out.add(String.valueOf(o));
        return out;
    }

    private static List<String> itemNames(Object v) {
        List<String> out = new ArrayList<>();
        if (v instanceof List<?> l) {
            for (Object o : l) {
                if (o instanceof Map<?, ?> m && m.get("name") != null) out.add(String.valueOf(m.get("name")));
                else if (o != null) out.add(String.valueOf(o));
            }
        }
        return out;
    }
}
