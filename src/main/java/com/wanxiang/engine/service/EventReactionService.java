package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.turn.TurnStateApplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 事件反应规则（剧本数据驱动）：本回合 newEvents 命中 when 条件时，由引擎应用 effects。
 * 支持效果：flags / affinity / facts / intents / notice；默认 once=true（触发后不再重复）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EventReactionService {

    private final TurnStateApplier turnStateApplier;
    private final WorldIntentService worldIntentService;
    private final ObjectMapper om;

    public void apply(SaveState st, JsonNode deltas) {
        List<Object> rules = SaveStateData.of(st).eventReactions();
        if (rules.isEmpty()) return;
        List<String> summaries = new ArrayList<>();
        for (JsonNode ne : deltas.path("newEvents")) {
            String summary = ne.path("summary").asText("");
            if (!summary.isBlank()) summaries.add(summary);
        }
        if (summaries.isEmpty()) return;

        SaveStateData stateData = SaveStateData.of(st);
        Set<String> fired = new LinkedHashSet<>(stateData.eventReactionsFired());
        List<String> notices = new ArrayList<>(stateData.reactionNotices());
        int idx = 0;
        for (Object o : rules) {
            int i = idx++;
            if (!(o instanceof Map<?, ?> r)) continue;
            String id = r.get("id") == null ? "reaction_" + i : String.valueOf(r.get("id"));
            boolean once = !(r.get("once") instanceof Boolean b) || b;
            if (once && fired.contains(id)) continue;
            if (!matches(r.get("when"), st, summaries)) continue;
            Map<?, ?> effects = r.get("effects") instanceof Map<?, ?> em ? em : Map.of();

            if (effects.get("flags") instanceof Map<?, ?> flags) {
                JsonNode node = om.valueToTree(flags);
                turnStateApplier.applyFlags(st, node);
            }
            if (effects.get("facts") instanceof List<?> facts) {
                JsonNode node = om.valueToTree(facts);
                turnStateApplier.applyDynamicFacts(st, node);
            }
            if (effects.get("affinity") instanceof Map<?, ?> affinity) {
                JsonNode node = om.valueToTree(affinity);
                turnStateApplier.applyAffinity(st, node, "事件反应：" + id);
            }
            if (effects.get("intents") instanceof List<?> intents) {
                JsonNode node = om.valueToTree(intents);
                worldIntentService.startIntents(st, node);
            }
            if (effects.get("notice") != null && !String.valueOf(effects.get("notice")).isBlank()) {
                notices.add(String.valueOf(effects.get("notice")));
            }
            if (once) fired.add(id);
            log.info("事件反应触发：{}", id);
        }
        stateData.eventReactionsFired(fired);
        stateData.reactionNotices(notices);
    }

    private boolean matches(Object whenObj, SaveState st, List<String> summaries) {
        if (!(whenObj instanceof Map<?, ?> w)) return true;
        if (w.get("flag") != null) {
            Object raw = SaveStateData.of(st).flags().get(String.valueOf(w.get("flag")));
            boolean actual = Boolean.TRUE.equals(raw) || "true".equalsIgnoreCase(String.valueOf(raw));
            boolean want = !(w.get("equals") instanceof Boolean b) || b;
            if (actual != want) return false;
        }
        List<String> needles = new ArrayList<>();
        if (w.get("eventContains") != null) needles.add(String.valueOf(w.get("eventContains")));
        if (w.get("eventContainsAny") instanceof List<?> list) {
            for (Object o : list) needles.add(String.valueOf(o));
        }
        if (needles.isEmpty()) return true;
        for (String summary : summaries) {
            for (String needle : needles) {
                if (!needle.isBlank() && summary.contains(needle)) return true;
            }
        }
        return false;
    }
}
