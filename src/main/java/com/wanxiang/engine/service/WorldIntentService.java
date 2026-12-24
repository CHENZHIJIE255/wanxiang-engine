package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.domain.arc.Arc;
import com.wanxiang.engine.domain.event.Event;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.domain.shared.Scope;
import com.wanxiang.engine.service.store.ArcStore;
import com.wanxiang.engine.service.store.EventStore;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.ArcData;
import com.wanxiang.engine.service.state.SaveStateData;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 世界意图引擎：
 * 1) 反派威胁按时间推进（arc.data.threats → threatProgress / 失败结局）；
 * 2) 通用意图/差事（队友或 NPC 被指派的目标）按时间推进（save.data.intents → intentNotices/事件）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorldIntentService {

    private static final int MAX_ACTIVE_INTENTS = 5;

    private final ArcStore arcStore;
    private final EventStore eventStore;
    private final IdGen idGen;
    private final ActorReader actorReader;

    /** 反派自主推进：每个威胁按“每小时一步”往前走，被擒/死亡则冻结；走到头直接触发失败结局 */
    @SuppressWarnings("unchecked")
    public void advanceThreats(SaveState st, int minutes) {
        if (st == null) return;
        SaveStateData stateData = SaveStateData.of(st);
        if (stateData.ending() != null) return;
        String arcId = stateData.activeArc();
        Arc arc = arcStore.findArcById(arcId).orElse(null);
        if (arc == null) return;
        List<Map<String, Object>> list = ArcData.of(arc).threats();
        if (list.isEmpty()) return;
        Map<String, Object> prog = new LinkedHashMap<>(stateData.threatProgress());
        List<String> notices = new ArrayList<>(stateData.threatNotices());
        Map<String, Object> status = stateData.npcStatus();
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> m)) continue;
            String name = String.valueOf(m.get("name"));
            Object stt = status.get(name);
            if ("captured".equals(stt) || "dead".equals(stt)) continue; // left=离场，但计划仍在幕后推进
            List<?> steps = m.get("steps") instanceof List<?> l ? l : List.of();
            if (steps.isEmpty()) continue;
            double hps = m.get("hoursPerStep") instanceof Number n ? n.doubleValue() : 2.0;
            int perStep = (int) Math.max(1, Math.round(hps * 60));
            Map<String, Object> ps = prog.get(name) instanceof Map ? (Map<String, Object>) prog.get(name) : new LinkedHashMap<>();
            int step = StateData.num(ps.get("step"), 0);
            int mins = StateData.num(ps.get("minutes"), 0) + minutes;
            while (mins >= perStep && step < steps.size()) {
                mins -= perStep;
                step++;
                if (step < steps.size()) {
                    String txt = PromptLabels.get("world_intent.001") + name + PromptLabels.get("world_intent.002") + steps.get(step) + PromptLabels.get("world_intent.003");
                    notices.add(txt);
                    eventStore.save(Event.builder().id(idGen.next("e")).day(st.getDay()).hour(st.getHour()).minute(st.getMinute())
                            .regionId(st.getLocationId()).summary(PromptLabels.get("world_intent.004") + name + PromptLabels.get("world_intent.005") + steps.get(step)).importance(0.7)
                            .scope(Scope.LOCAL).turnNo(stateData.turnNo()).build());
                }
            }
            ps.put("step", step);
            ps.put("minutes", mins);
            prog.put(name, ps);
            if (step >= steps.size()) {
                String fail = m.get("failOutcome") != null ? String.valueOf(m.get("failOutcome")) : "e1";
                stateData.ending(fail);
                arcStore.findArcById(arcId).ifPresent(a -> { a.setStatus("DONE"); arcStore.saveArc(a); });
                eventStore.save(Event.builder().id(idGen.next("e")).day(st.getDay()).hour(st.getHour()).minute(st.getMinute())
                        .regionId(st.getLocationId()).summary(PromptLabels.get("world_intent.006") + name + PromptLabels.get("world_intent.007") + steps.get(steps.size() - 1))
                        .importance(1.0).scope(Scope.GLOBAL).turnNo(stateData.turnNo()).build());
                // 一旦触发失败结局就停止推进，避免同一回合多个威胁完成时互相覆盖结局
                break;
            }
        }
        stateData.threatProgress(prog);
        stateData.threatNotices(notices);
    }

    /** 登记新的意图/差事：owner 必须是已登记角色；steps 最多 6 步，按 minutesPerStep/hoursPerStep 推进 */
    public void startIntents(SaveState st, JsonNode arr) {
        if (arr == null || !arr.isArray() || arr.isEmpty()) return;
        SaveStateData stateData = SaveStateData.of(st);
        Map<String, Object> intents = new LinkedHashMap<>(stateData.intents());
        long active = intents.values().stream()
                .filter(v -> v instanceof Map<?, ?> m && "active".equals(statusOf(m)))
                .count();
        for (JsonNode n : arr) {
            if (!n.isObject()) continue;
            ActorView owner = actorReader.find(n.path("owner").asText("")).orElse(null);
            if (owner == null) {
                log.warn(PromptLabels.get("world_intent.008"), n.path("owner").asText(""));
                continue;
            }
            String goal = n.path("goal").asText("").trim();
            if (goal.isBlank()) continue;
            boolean duplicate = intents.values().stream().anyMatch(v -> v instanceof Map<?, ?> m
                    && "active".equals(statusOf(m))
                    && owner.name().equals(String.valueOf(m.get("owner")))
                    && goal.equals(String.valueOf(m.get("goal"))));
            if (duplicate) continue;
            if (active >= MAX_ACTIVE_INTENTS) {
                log.warn(PromptLabels.get("world_intent.009"), MAX_ACTIVE_INTENTS, owner.name(), goal);
                break;
            }
            List<String> steps = new ArrayList<>();
            for (JsonNode s : n.path("steps")) {
                String t = s.isTextual() ? s.asText() : s.path("text").asText("");
                t = t == null ? "" : t.trim();
                if (!t.isBlank()) steps.add(t);
            }
            if (steps.isEmpty()) steps.add(goal);
            if (steps.size() > 6) steps = new ArrayList<>(steps.subList(0, 6));
            int perStep = 60;
            if (n.path("minutesPerStep").isNumber()) perStep = n.path("minutesPerStep").asInt(60);
            else if (n.path("hoursPerStep").isNumber()) perStep = (int) Math.round(n.path("hoursPerStep").asDouble(1.0) * 60);
            perStep = Math.max(5, Math.min(perStep, 1440));

            Map<String, Object> im = new LinkedHashMap<>();
            im.put("id", idGen.next("in"));
            im.put("owner", owner.name());
            im.put("ownerId", owner.id());
            im.put("goal", goal);
            im.put("steps", steps);
            im.put("step", 0);
            im.put("minutes", 0);
            im.put("minutesPerStep", perStep);
            im.put("status", "active");
            im.put("createdTurn", stateData.turnNo() + 1);
            intents.put(String.valueOf(im.get("id")), im);
            active++;
        }
        stateData.intents(intents);
    }

    /** 推进通用意图/差事；owner 被擒/死亡时冻结；完成时产生事件与完成提醒 */
    @SuppressWarnings("unchecked")
    public void advanceIntents(SaveState st, int minutes) {
        if (st == null) return;
        SaveStateData stateData = SaveStateData.of(st);
        if (stateData.ending() != null) return;
        Map<String, Object> intents = new LinkedHashMap<>(stateData.intents());
        if (intents.isEmpty()) return;
        List<String> notices = new ArrayList<>(stateData.intentNotices());
        Map<String, Object> status = stateData.npcStatus();
        for (Map.Entry<String, Object> en : intents.entrySet()) {
            if (!(en.getValue() instanceof Map<?, ?> raw)) continue;
            Map<String, Object> im = raw instanceof Map ? (Map<String, Object>) raw : new LinkedHashMap<>();
            if (!"active".equals(statusOf(im))) continue;
            String ownerName = im.get("owner") == null ? "" : String.valueOf(im.get("owner"));
            Object stt = status.get(ownerName);
            if ("captured".equals(stt) || "dead".equals(stt)) continue;
            List<?> steps = im.get("steps") instanceof List<?> sl ? sl : List.of();
            if (steps.isEmpty()) {
                im.put("status", "done");
                intents.put(en.getKey(), im);
                continue;
            }
            int perStep = Math.max(1, StateData.num(im.get("minutesPerStep"), 60));
            int step = StateData.num(im.get("step"), 0);
            int mins = StateData.num(im.get("minutes"), 0) + minutes;
            while (mins >= perStep && step < steps.size()) {
                mins -= perStep;
                step++;
                if (step < steps.size()) {
                    String txt = PromptLabels.get("world_intent.010") + ownerName + PromptLabels.get("world_intent.011") + im.get("goal") + PromptLabels.get("world_intent.012") + steps.get(step - 1) + PromptLabels.get("world_intent.003");
                    notices.add(txt);
                    eventStore.save(Event.builder().id(idGen.next("e")).day(st.getDay()).hour(st.getHour()).minute(st.getMinute())
                            .regionId(st.getLocationId()).summary(PromptLabels.get("world_intent.013") + ownerName + PromptLabels.get("world_intent.005") + steps.get(step - 1))
                            .importance(0.5).scope(Scope.LOCAL).turnNo(stateData.turnNo()).build());
                } else {
                    String txt = PromptLabels.get("world_intent.014") + ownerName + PromptLabels.get("world_intent.015") + im.get("goal") + PromptLabels.get("world_intent.003");
                    notices.add(txt);
                    eventStore.save(Event.builder().id(idGen.next("e")).day(st.getDay()).hour(st.getHour()).minute(st.getMinute())
                            .regionId(st.getLocationId()).summary(PromptLabels.get("world_intent.016") + ownerName + PromptLabels.get("world_intent.005") + im.get("goal"))
                            .importance(0.6).scope(Scope.LOCAL).turnNo(stateData.turnNo()).build());
                }
            }
            im.put("step", step);
            im.put("minutes", mins);
            if (step >= steps.size()) im.put("status", "done");
            intents.put(en.getKey(), im);
        }
        stateData.intents(intents);
        stateData.intentNotices(notices);
    }
    /**
     * 允许事实层/记录员在叙事明确完成差事时结束或调整进行中的意图：
     * [{"id":"可选","owner":"角色名","goal":"原目标","status":"done|active","step":可选}]
     */
    public int applyIntentUpdates(SaveState st, JsonNode updates) {
        if (updates == null || !updates.isArray() || updates.isEmpty()) return 0;
        SaveStateData stateData = SaveStateData.of(st);
        Map<String, Object> intents = new LinkedHashMap<>(stateData.intents());
        if (intents.isEmpty()) return 0;
        int changed = 0;
        for (JsonNode u : updates) {
            if (!u.isObject()) continue;
            String id = u.path("id").asText("").trim();
            String ownerRaw = u.path("owner").asText("").trim();
            ActorView owner = ownerRaw.isBlank() ? null : actorReader.find(ownerRaw).orElse(null);
            String ownerName = owner != null ? owner.name() : ownerRaw;
            String goal = u.path("goal").asText("").trim();
            String statusRaw = u.path("status").asText("").trim().toLowerCase();
            Integer wantedStep = u.has("step") && u.path("step").isNumber() ? u.path("step").asInt() : null;
            for (Map.Entry<String, Object> en : intents.entrySet()) {
                if (!(en.getValue() instanceof Map<?, ?> raw)) continue;
                @SuppressWarnings("unchecked")
                Map<String, Object> im = raw instanceof Map ? (Map<String, Object>) raw : new LinkedHashMap<>();
                if (!"active".equals(statusOf(im))) continue;
                boolean match = (!id.isBlank() && id.equals(en.getKey()))
                        || (id.isBlank() && (ownerName.isBlank() || ownerName.equals(String.valueOf(im.get("owner"))))
                        && (goal.isBlank() || goalOverlaps(goal, String.valueOf(im.get("goal")))));
                if (!match) continue;
                boolean touched = false;
                if (("done".equals(statusRaw) || "completed".equals(statusRaw) || PromptLabels.get("world_intent.017").equals(statusRaw)) ) {
                    im.put("status", "done");
                    Object steps = im.get("steps");
                    if (steps instanceof List<?> sl) im.put("step", sl.size());
                    im.put("minutes", 0);
                    touched = true;
                } else if ("active".equals(statusRaw) || "cancel".equals(statusRaw) || "cancelled".equals(statusRaw)) {
                    if ("active".equals(statusRaw)) {
                        im.put("status", "active");
                        touched = true;
                    }
                }
                if (wantedStep != null && wantedStep >= 0) {
                    im.put("step", wantedStep);
                    touched = true;
                }
                if (touched) { intents.put(en.getKey(), im); changed++; break; }
            }
        }
        stateData.intents(intents);
        return changed;
    }

    private static boolean goalOverlaps(String a, String b) {
        if (a == null || b == null || a.isBlank() || b.isBlank()) return false;
        return a.equals(b) || a.contains(b) || b.contains(a);
    }

    private static String statusOf(Map<?, ?> m) {
        Object v = m.get("status");
        return v == null ? "active" : String.valueOf(v);
    }
}
