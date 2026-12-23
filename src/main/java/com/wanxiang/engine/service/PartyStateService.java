package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.entity.Actor;
import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.service.prompt.PromptLabels;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 队伍/临时同行者位置状态：归一化模型输出并合并进存档 data.partyStatus */
@Slf4j
@Service
@RequiredArgsConstructor
public class PartyStateService {

    private static final Pattern PARTY_WHERE =
            Pattern.compile(PromptLabels.get("party_state.001"));

    private final ActorDirectory actorDirectory;

    /**
     * 归一化 party_status 的 mode/where：模型常把 "with"/"left"/"remote" 写进 where，
     * 或把 mode 写成这些词——统一成 with|away|remote|gone，并清掉 where 里的模式前缀。
     * 返回 [mode, where]。
     */
    public static String[] normalizePartyState(String rawMode, String rawWhere) {
        String mode = rawMode == null ? "" : rawMode.trim().toLowerCase();
        String where = rawWhere == null ? "" : rawWhere.trim();
        String wl = where.toLowerCase();
        if (wl.startsWith("left") || wl.startsWith("gone") || mode.equals("left") || mode.equals("gone")
                || where.contains(PromptLabels.get("party_state.002")) || where.contains(PromptLabels.get("party_state.003")) || where.contains(PromptLabels.get("party_state.004")) || where.contains(PromptLabels.get("party_state.005"))
                || where.contains(PromptLabels.get("party_state.006")) || where.contains(PromptLabels.get("party_state.007"))) {
            mode = "gone";
        } else if (mode.startsWith("remote") || wl.startsWith("remote") || where.contains(PromptLabels.get("party_state.008"))
                || where.contains(PromptLabels.get("party_state.009")) || where.contains(PromptLabels.get("party_state.010")) || where.contains(PromptLabels.get("party_state.011"))) {
            mode = "remote";
        } else if (mode.startsWith("with") || wl.startsWith("with") || where.contains(PromptLabels.get("party_state.012"))
                || where.contains(PromptLabels.get("party_state.013")) || (where.contains(PromptLabels.get("party_state.014")) && !where.contains(PromptLabels.get("party_state.015")))) {
            mode = "with";
        } else if (mode.startsWith("separate")) {
            mode = "away";
        } else if (!mode.startsWith("away")) {
            mode = "away";
        }
        Matcher m = PARTY_WHERE.matcher(where);
        if (m.matches()) where = m.group(2) != null ? m.group(2).trim() : "";
        return new String[]{mode, where};
    }

    /** 合并队友位置/状态：partyStatus: {角色名: {mode: with|away|remote|gone, where: "..."}} */
    public void applyPartyStatus(SaveState st, JsonNode ps) {
        boolean hasPs = ps != null && ps.isObject();
        if (!hasPs && !(st.getData().get("partyStatus") instanceof Map<?, ?>)) return;
        Map<String, Object> all = StateData.map(st, "partyStatus");
        purgeInvalidEntries(st, all);
        if (hasPs) applyStatusTo(st, all, ps);
        st.getData().put("partyStatus", all);
    }

    /** 只读视图：旧 partyStatus 叠加本回合 deltas.party_status，供审校等“生效状态”预览使用 */
    public Map<String, Object> mergedPartyStatus(SaveState st, JsonNode ps) {
        Map<String, Object> all = new LinkedHashMap<>();
        if (st.getData().get("partyStatus") instanceof Map<?, ?> old) {
            for (Map.Entry<?, ?> en : old.entrySet()) {
                if (!(en.getValue() instanceof Map<?, ?> em)) continue;
                String key = String.valueOf(en.getKey());
                if (key.equals(st.getPlayerId()) || key.equals(actorDirectory.nameOf(st.getPlayerId()))) continue;
                Map<String, Object> entry = new LinkedHashMap<>();
                for (Map.Entry<?, ?> f : em.entrySet()) entry.put(String.valueOf(f.getKey()), f.getValue());
                all.put(key, entry);
            }
        }
        purgeInvalidEntries(st, all);
        if (ps != null && ps.isObject()) applyStatusTo(st, all, ps);
        return all;
    }

    private boolean isPartyMember(SaveState st, String actorId) {
        return st.getData().get("party") instanceof List<?> party
                && party.stream().anyMatch(id -> actorId.equals(String.valueOf(id)));
    }

    private boolean isTransientActor(Actor a) {
        Object t = a.getData().get("transient");
        return Boolean.TRUE.equals(t) || "true".equalsIgnoreCase(String.valueOf(t));
    }

    /** 清理历史残留：主角自己、未登记角色、以及既非队伍成员又非临时随从的 NPC */
    private void purgeInvalidEntries(SaveState st, Map<String, Object> all) {
        for (String key : new ArrayList<>(all.keySet())) {
            Actor a = actorDirectory.find(key);
            if (a == null || a.getId().equals(st.getPlayerId())) { all.remove(key); continue; }
            if (!isPartyMember(st, a.getId()) && !isTransientActor(a)) all.remove(key);
        }
    }

    private void applyStatusTo(SaveState st, Map<String, Object> all, JsonNode ps) {
        ps.fields().forEachRemaining(e -> {
            Actor actor = actorDirectory.find(e.getKey());
            if (actor == null) { log.warn(PromptLabels.get("party_state.016"), e.getKey()); return; }
            if (actor.getId().equals(st.getPlayerId())) {
                log.warn(PromptLabels.get("party_state.017"), e.getKey());
                return;
            }
            String name = actor.getName();
            if (!isPartyMember(st, actor.getId()) && !isTransientActor(actor)) {
                log.warn(PromptLabels.get("party_state.018"), e.getKey());
                return;
            }
            JsonNode v = e.getValue();
            String rawMode, rawWhere;
            if (v.isObject()) {
                rawMode = v.path("mode").asText("");
                rawWhere = v.path("where").asText("");
            } else {
                rawMode = "";
                rawWhere = v.asText("");
            }
            String[] norm = normalizePartyState(rawMode, rawWhere);
            String where = norm[1];
            if (where.isBlank() && all.get(name) instanceof Map<?, ?> prev
                    && norm[0].equals(String.valueOf(prev.get("mode")))
                    && prev.get("where") != null) {
                where = String.valueOf(prev.get("where"));
            }
            Map<String, Object> entry = new LinkedHashMap<>();
            if ("gone".equals(norm[0])) {
                if (isPartyMember(st, actor.getId())) {
                    // 正式队友不会因为 gone 被删除后回退成默认“随行”，而是保持“不在身边”
                    entry.put("mode", "away");
                    entry.put("where", where);
                    all.put(name, entry);
                } else {
                    all.remove(name);
                }
            } else {
                entry.put("mode", norm[0]);
                entry.put("where", where);
                all.put(name, entry);
            }
        });
    }
}
