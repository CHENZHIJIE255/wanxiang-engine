package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.actor.Attitude;
import com.wanxiang.engine.domain.actor.Belief;
import com.wanxiang.engine.domain.shared.BeliefLayer;
import com.wanxiang.engine.domain.event.Event;
import com.wanxiang.engine.domain.event.EventActor;
import com.wanxiang.engine.domain.shared.EventRole;
import com.wanxiang.engine.domain.event.Memory;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.domain.shared.Scope;
import com.wanxiang.engine.domain.shared.TruthValue;
import com.wanxiang.engine.service.store.AttitudeStore;
import com.wanxiang.engine.service.store.BeliefStore;
import com.wanxiang.engine.service.FactTextPolicy;
import com.wanxiang.engine.service.IdGen;
import com.wanxiang.engine.service.MemoryMetadataService;
import com.wanxiang.engine.service.StateData;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.store.EventStore;
import com.wanxiang.engine.service.store.MemoryStore;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** 把本回合 deltas 落到存档/动态表：事件记忆、好感、本局设定、物品、flags、信念 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TurnStateApplier {

    private final EventStore eventStore;
    private final MemoryStore memoryStore;
    private final AttitudeStore attitudeStore;
    private final BeliefStore beliefStore;
    private final IdGen idGen;
    private final ActorReader actorReader;
    private final MemoryMetadataService memoryMetadataService;

    private static final int MAX_MEMORIES_PER_ACTOR_PER_TURN = 3;
    private static final int MAX_MEMORY_NOTE_CHARS = 512;

    /** 事件 + 目击者 + 记忆（支持 memory_notes 主观版本）；返回第一条事件摘要用于好感记录 */
    public String recordEventsAndMemories(SaveState st, JsonNode deltas, List<String> eventIds) {
        JsonNode memNotes = deltas.path("memory_notes");
        Map<String, List<Memory>> memoryCache = new LinkedHashMap<>();
        Map<String, Integer> addedByActor = new LinkedHashMap<>();
        Set<String> consumedNoteKeys = new LinkedHashSet<>();
        SaveStateData data = SaveStateData.of(st);
        int memoryTurn = data.turnNo() + 1;
        String firstSummary = null;
        for (JsonNode ne : deltas.path("newEvents")) {
            String summary = ne.path("summary").asText(PromptLabels.get("turn_state_applier.001"));
            if (firstSummary == null) firstSummary = summary;
            Event e = Event.builder().id(idGen.next("e"))
                    .day(st.getDay()).hour(st.getHour()).minute(st.getMinute())
                    .regionId(st.getLocationId()).summary(summary).importance(0.5)
                    .scope(Scope.LOCAL).turnNo(data.turnNo()).build();
            eventStore.save(e);
            eventIds.add(e.getId());

            // 目击者以 witnessed_by 为准（玩家只是普通目击者之一）；只有完全没给 witnessed_by 时才退回给玩家
            List<String> witnesses = new ArrayList<>();
            for (JsonNode w : ne.path("witnessed_by")) {
                String raw = w.asText("").trim();
                if (raw.isEmpty()) continue;
                ActorView wa = actorReader.find(raw).orElse(null);
                String id = wa != null ? wa.id() : null;
                if (id != null) witnesses.add(id);
            }
            if (witnesses.isEmpty() && st.getPlayerId() != null) witnesses.add(st.getPlayerId());
            for (String actorId : witnesses.stream().distinct().toList()) {
                eventStore.saveEventActor(EventActor.builder().eventId(e.getId()).actorId(actorId)
                        .role(actorId.equals(st.getPlayerId()) ? EventRole.ACTOR : EventRole.WITNESS).build());
                String actorName = actorReader.find(actorId).map(ActorView::name).orElse(actorId);
                JsonNode noteNode = null;
                if (memNotes.has(actorName)) {
                    noteNode = memNotes.get(actorName);
                    consumedNoteKeys.add(actorName);
                    if (memNotes.has(actorId)) consumedNoteKeys.add(actorId);
                } else if (memNotes.has(actorId)) {
                    noteNode = memNotes.get(actorId);
                    consumedNoteKeys.add(actorId);
                }
                String note = PromptLabels.get("turn_state_applier.002") + summary;
                String emotion = PromptLabels.get("turn_state_applier.003");
                double salience = 0.5;
                if (noteNode != null && noteNode.isObject()) {
                    if (!noteNode.path("note").asText("").isBlank()) note = noteNode.path("note").asText();
                    if (!noteNode.path("emotion").asText("").isBlank()) emotion = noteNode.path("emotion").asText();
                    if (noteNode.has("salience")) salience = noteNode.path("salience").asDouble(0.5);
                }
                appendMemory(st, actorId, e.getId(), note, emotion, salience,
                        summary + "\n" + note, noteNode, "event", memoryTurn, memoryCache, addedByActor);
            }
        }
        // memory_notes 里没有对应 newEvents 的条目也保留为独立记忆（避免角色自己写下的记忆静默丢失）
        var noteFields = memNotes.fields();
        while (noteFields.hasNext()) {
            Map.Entry<String, JsonNode> en = noteFields.next();
            if (consumedNoteKeys.contains(en.getKey())) continue;
            if (en.getValue() == null || !en.getValue().isObject()) continue;
            ActorView actor = actorReader.find(en.getKey()).orElse(null);
            if (actor == null) continue;
            JsonNode noteNode = en.getValue();
            String note = noteNode.path("note").asText("");
            if (note.isBlank()) continue;
            String emotion = noteNode.path("emotion").asText("");
            if (emotion.isBlank()) emotion = PromptLabels.get("turn_state_applier.003");
            double salience = noteNode.has("salience") ? noteNode.path("salience").asDouble(0.65) : 0.65;
            appendMemory(st, actor.id(), "", note, emotion, salience,
                    note, noteNode, "note", memoryTurn, memoryCache, addedByActor);
        }
        return firstSummary;
    }

    /** 写入端去重/限流：同一角色同一回合最多新增 3 条记忆，归一化后重复的 note 只提升 salience 不重复落库 */
    private boolean appendMemory(SaveState st, String actorId, String eventId, String rawNote, String rawEmotion,
                                 double rawSalience, String subjectText, JsonNode noteNode, String defaultKind, int turnNo,
                                 Map<String, List<Memory>> cache, Map<String, Integer> addedByActor) {
        String note = normalizeNote(rawNote);
        if (note.isEmpty()) return false;
        List<Memory> existing = cache.computeIfAbsent(actorId,
                id -> new ArrayList<>(memoryStore.findByActorIdOrderBySalienceDesc(id)));
        String subjectIds = memoryMetadataService.subjectIds(actorId, subjectText, noteNode);
        String keywords = memoryMetadataService.keywords(note, noteNode);
        String kind = memoryMetadataService.kind(noteNode, defaultKind);
        String key = normalizeKey(note);
        for (Memory m : existing) {
            if (m == null || m.getNote() == null) continue;
            if (normalizeKey(m.getNote()).equals(key)) {
                boolean changed = false;
                double salience = clampSalience(rawSalience);
                if (salience > m.getSalience()) {
                    m.setSalience(salience);
                    changed = true;
                }
                String mergedSubjects = mergeSubjectIds(m.getSubjectIds(), subjectIds);
                if (!mergedSubjects.equals(m.getSubjectIds() == null ? "" : m.getSubjectIds())) {
                    m.setSubjectIds(mergedSubjects);
                    changed = true;
                }
                if ((m.getKeywords() == null || m.getKeywords().isBlank()) && !keywords.isBlank()) {
                    m.setKeywords(keywords);
                    changed = true;
                }
                if (changed) memoryStore.save(m);
                return false;
            }
        }
        int count = addedByActor.getOrDefault(actorId, 0);
        if (count >= MAX_MEMORIES_PER_ACTOR_PER_TURN) {
            log.debug("角色 {} 本回合新增记忆已达上限 {}，忽略重复/次要注意", actorId, MAX_MEMORIES_PER_ACTOR_PER_TURN);
            return false;
        }
        String emotion = rawEmotion == null || rawEmotion.isBlank()
                ? PromptLabels.get("turn_state_applier.003") : normalizeNote(rawEmotion, 32);
        Memory m = Memory.builder().id(idGen.next("m")).actorId(actorId).eventId(eventId == null ? "" : eventId)
                .note(note).emotion(emotion).salience(clampSalience(rawSalience))
                .day(st.getDay()).hour(st.getHour()).minute(st.getMinute()).important(false)
                .subjectIds(subjectIds).kind(kind).keywords(keywords).turnNo(turnNo).build();
        memoryStore.save(m);
        existing.add(m);
        addedByActor.put(actorId, count + 1);
        return true;
    }

    private static String mergeSubjectIds(String existingRaw, String incomingRaw) {
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        ids.addAll(MemoryMetadataService.parseSubjectIds(existingRaw));
        ids.addAll(MemoryMetadataService.parseSubjectIds(incomingRaw));
        return ids.isEmpty() ? "" : "," + String.join(",", ids) + ",";
    }

    private static String normalizeNote(String raw) {
        return normalizeNote(raw, MAX_MEMORY_NOTE_CHARS);
    }

    private static String normalizeNote(String raw, int max) {
        if (raw == null) return "";
        String note = raw.trim().replaceAll("\\s+", " ");
        if (note.length() > max) note = note.substring(0, Math.max(0, max - 1)) + PromptLabels.get("turn_pipeline.014");
        return note;
    }

    private static String normalizeKey(String raw) {
        if (raw == null) return "";
        return raw.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static double clampSalience(double raw) {
        if (!Double.isFinite(raw)) return 0.5;
        return Math.max(0.0, Math.min(1.0, raw));
    }

    /** 好感（NPC 对玩家） */
    public void applyAffinity(SaveState st, JsonNode aff, String deed) {
        if (aff == null || !aff.isObject()) return;
        aff.fields().forEachRemaining(en -> {
            String id = actorReader.find(en.getKey()).map(ActorView::id).orElse(null);
            double dv = en.getValue().asDouble(0);
            if (id != null && dv != 0) {
                attitudeStore.save(Attitude.builder().id(idGen.next("a"))
                        .observerId(id).targetId(st.getPlayerId()).deed(deed)
                        .sentiment(dv).confidence(1.0).source(PromptLabels.get("turn_state_applier.004")).day(st.getDay()).build());
            }
        });
    }

    /**
     * 把模型新确立的设定（地点/规则/组织）登记进本局设定：
     * - 跳过进行中的临时状态，避免过期信息长期堆积；
     * - 每个存档最多保留 1 条动态“门禁/流程规则”型事实，后续类似 new_facts 一律忽略，
     *   防止 AI 对同一阻碍连续追加条件（moving goalposts）。
     */
    public void applyDynamicFacts(SaveState st, JsonNode arr) {
        if (arr == null || !arr.isArray()) return;
        SaveStateData data = SaveStateData.of(st);
        List<String> facts = data.facts();
        long ruleLikeCount = facts.stream().filter(FactTextPolicy::isRuleLikeFact).count();
        for (JsonNode n : arr) {
            String t = n.isTextual() ? n.asText() : n.path("text").asText("");
            t = t == null ? "" : t.trim();
            if (t.isBlank() || facts.contains(t)) continue;
            if (FactTextPolicy.isEphemeralFact(t)) {
                log.debug(PromptLabels.get("turn_state_applier.053"), t);
                continue;
            }
            if (FactTextPolicy.isRuleLikeFact(t)) {
                if (ruleLikeCount >= 1) {
                    log.info(PromptLabels.get("turn_state_applier.054"), t);
                    continue;
                }
                ruleLikeCount++;
            }
            if (facts.size() >= 40) break;
            facts.add(t);
        }
        data.facts(facts);
    }

    public void applyItems(SaveState st, JsonNode items) {
        if (items == null || items.isNull()) return;
        SaveStateData data = SaveStateData.of(st);
        List<Map<String, Object>> inv = data.inventory();
        if (items.isArray()) {
            for (JsonNode n : items) applyItemOp(inv, n);
        } else if (items.isObject()) {
            items.path("add").forEach(n -> applyItemOp(inv, n));
            items.path("remove").forEach(n -> {
                String name = n.isObject() ? n.path("name").asText("") : n.asText("");
                if (!name.isBlank()) adjustItem(inv, name, -9999, "");
            });
        }
        data.inventory(inv);
    }

    private void applyItemOp(List<Map<String, Object>> inv, JsonNode n) {
        String name; int count; String worldItem = "";
        if (n.isTextual()) { name = n.asText(); count = 1; }
        else {
            name = n.path("name").asText("");
            count = n.path("count").asInt(1);
            worldItem = n.path("worldItem").asText("").trim();
        }
        if (!name.isBlank()) adjustItem(inv, name, count, worldItem);
    }

    private void adjustItem(List<Map<String, Object>> inv, String name, int delta, String worldItem) {
        String wide = worldItem == null ? "" : worldItem.trim();
        Map<String, Object> target = null;
        for (Map<String, Object> m : inv) {
            if (name.equals(m.get("name"))) { target = m; break; }
        }
        if (target == null && !wide.isEmpty()) {
            for (Map<String, Object> m : inv) {
                if (wide.equals(String.valueOf(m.getOrDefault("worldItem", "")))) { target = m; break; }
            }
        }
        if (target != null) {
            int c = StateData.num(target.get("count"), 1);
            if (delta <= -9999 || c + delta <= 0) {
                inv.remove(target);
            } else {
                target.put("count", c + delta);
                if (!wide.isEmpty() && (target.get("worldItem") == null || String.valueOf(target.get("worldItem")).isBlank())) {
                    target.put("worldItem", wide);
                }
            }
            return;
        }
        if (delta > 0 && delta < 9999) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", name); m.put("count", delta);
            if (!wide.isEmpty()) m.put("worldItem", wide);
            inv.add(m);
        }
    }

    public void applyFlags(SaveState st, JsonNode flags) {
        if (flags == null || !flags.isObject()) return;
        SaveStateData data = SaveStateData.of(st);
        Map<String, Object> m = data.flags();
        flags.fields().forEachRemaining(e -> m.put(e.getKey(), e.getValue().isBoolean() ? e.getValue().asBoolean() : e.getValue().asText()));
        data.flags(m);
    }

    public void applyBeliefUpdates(SaveState st, JsonNode updates) {
        if (updates == null || !updates.isArray()) return;
        for (JsonNode u : updates) {
            String holder = actorReader.find(u.path("actor").asText("")).map(ActorView::id).orElse(null);
            if (holder == null) holder = st.getPlayerId();
            String text = u.path("text").asText("");
            if (text.isBlank()) continue;
            List<Belief> exist = beliefStore.findByHolderId(holder);
            Belief found = exist.stream().filter(b -> b.getText().equals(text)).findFirst().orElse(null);
            double cert = u.path("certainty").asDouble(0.8);
            if (found != null) {
                found.setCertainty(cert);
                String tv = u.path("truth").asText("");
                if (tv.equals("TRUE") || tv.equals("FALSE") || tv.equals("UNKNOWN")) found.setTruthValue(TruthValue.valueOf(tv));
                beliefStore.save(found);
            } else {
                TruthValue tv = TruthValue.UNKNOWN;
                String t = u.path("truth").asText("");
                if (t.equals("TRUE") || t.equals("FALSE")) tv = TruthValue.valueOf(t);
                beliefStore.save(Belief.builder().id(idGen.next("b")).holderId(holder).text(text)
                        .layer(BeliefLayer.CURRENT).certainty(cert).truthValue(tv).source(PromptLabels.get("turn_state_applier.004")).falsifiable(true).build());
            }
        }
    }
}
