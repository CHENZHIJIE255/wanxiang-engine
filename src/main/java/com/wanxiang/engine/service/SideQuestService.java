package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.SaveStateData;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 结构化支线任务（sideQuests）与门禁（gates）引擎状态机：
 * - AI 只能通过 deltas.side_quests / deltas.gates 提交结构化提案；
 * - 引擎校验结构/可解性/上限并写入存档，负责判定完成/失败、应用结果与生成上下文；
 * - 门禁按 npc+target 去重，条件满足后永久 open，禁止反复追加条件；
 * - 每个支线必须有 goal、steps、completion 与 successResult/failureResult，且为可选支线。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SideQuestService {

    public static final String QUESTS_KEY = "sideQuests";
    public static final String GATES_KEY = "gates";
    public static final String NOTICES_KEY = "sideQuestNotices";

    private static final int MAX_ACTIVE_QUESTS = 3;
    private static final int MAX_GATES = 20;
    private static final int MAX_STEPS = 6;
    private static final String ID_CHARS = "abcdefghijklmnopqrstuvwxyz0123456789";

    private final ActorReader actorReader;
    private final SideQuestConditionEvaluator conditions;

    // ================= 回合处理 =================

    public void processTurn(SaveState st, JsonNode deltas, JsonNode facts, String narration) {
        if (st == null) return;
        SaveStateData stateData = SaveStateData.of(st);
        int turn = stateData.turnNo() + 1;
        List<String> notices = new ArrayList<>();
        Map<String, Object> gates = new LinkedHashMap<>(stateData.gates());
        Map<String, Object> quests = new LinkedHashMap<>(stateData.sideQuests());
        ingestGates(st, gates, deltas, turn, notices);
        ingestQuests(st, quests, deltas, turn, notices);
        evaluateGates(st, gates, turn, notices);
        evaluateQuests(st, quests, turn, notices);
        stateData.gates(gates);
        stateData.sideQuests(quests);
        if (!notices.isEmpty()) stateData.sideQuestNotices(notices);
        else stateData.clearSideQuestNotices();
    }

    // ================= 门禁 =================

    @SuppressWarnings("unchecked")
    private void ingestGates(SaveState st, Map<String, Object> gates, JsonNode deltas, int turn, List<String> notices) {
        JsonNode arr = deltas == null ? null : deltas.path("gates");
        if (arr == null || !arr.isArray() || arr.isEmpty()) return;
        List<ActorView> regions = actorReader.regions();
        int added = 0;
        for (JsonNode p : arr) {
            if (p == null || !p.isObject() || added >= 2) continue;
            ActorView npc = actorReader.find(p.path("npc").asText("")).orElse(null);
            if (npc == null) {
                log.warn(PromptLabels.get("side_quest.001"), p.path("npc").asText(""));
                continue;
            }
            String target = p.path("target").asText("").trim();
            if (target.isBlank() || target.length() > 100) {
                log.warn(PromptLabels.get("side_quest.002"));
                continue;
            }
            Map<String, Object> requirement = conditions.parseCondition(p.path("requirement"), regions);
            if (requirement == null) {
                log.warn(PromptLabels.get("side_quest.003"), npc.name(), target);
                continue;
            }
            if (!conditions.conditionGroundable(st, requirement, deltas)) {
                log.warn(PromptLabels.get("side_quest.004"), npc.name(), requirement);
                continue;
            }
            String normTarget = target.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
            boolean duplicate = false;
            for (Object g : gates.values()) {
                if (!(g instanceof Map<?, ?> gm)) continue;
                if (npc.id().equals(String.valueOf(gm.get("npcId")))
                        && normTarget.equals(String.valueOf(gm.get("target")).toLowerCase(Locale.ROOT).replaceAll("\\s+", ""))) {
                    duplicate = true;
                    break;
                }
            }
            if (duplicate) {
                log.info(PromptLabels.get("side_quest.005"), npc.name(), target);
                continue;
            }
            if (gates.size() >= MAX_GATES) {
                log.info(PromptLabels.get("side_quest.006"), MAX_GATES);
                break;
            }
            String id = nextId("gate_", gates.keySet());
            Map<String, Object> gate = new LinkedHashMap<>();
            gate.put("id", id);
            gate.put("npc", npc.name());
            gate.put("npcId", npc.id());
            gate.put("target", target);
            gate.put("requirement", requirement);
            gate.put("status", "locked");
            gate.put("createdTurn", turn);
            gate.put("updatedTurn", turn);
            gates.put(id, gate);
            added++;
            notices.add(PromptLabels.get("side_quest.007") + npc.name() + PromptLabels.get("side_quest.008") + target + PromptLabels.get("side_quest.009") + conditions.conditionText(requirement) + PromptLabels.get("side_quest.010"));
        }
    }

    @SuppressWarnings("unchecked")
    private void evaluateGates(SaveState st, Map<String, Object> gates, int turn, List<String> notices) {
        for (Object o : gates.values()) {
            if (!(o instanceof Map<?, ?> raw)) continue;
            Map<String, Object> gate = (Map<String, Object>) raw;
            if ("open".equals(String.valueOf(gate.get("status")))) continue;
            Object req = gate.get("requirement");
            if (req instanceof Map<?, ?> rm && conditions.conditionMet(st, (Map<String, Object>) rm)) {
                gate.put("status", "open");
                gate.put("updatedTurn", turn);
                notices.add(PromptLabels.get("side_quest.011") + gate.get("npc") + PromptLabels.get("side_quest.012") + gate.get("target") + PromptLabels.get("side_quest.013"));
            }
        }
    }

    // ================= 支线 =================

    @SuppressWarnings("unchecked")
    private void ingestQuests(SaveState st, Map<String, Object> quests, JsonNode deltas, int turn, List<String> notices) {
        JsonNode arr = deltas == null ? null : deltas.path("side_quests");
        if (arr == null || !arr.isArray() || arr.isEmpty()) return;
        List<ActorView> regions = actorReader.regions();
        long active = quests.values().stream().filter(v -> v instanceof Map<?, ?> m && "active".equals(String.valueOf(m.get("status")))).count();
        int added = 0;
        for (JsonNode p : arr) {
            if (p == null || !p.isObject() || added >= 1) continue;
            String title = p.path("title").asText("").trim();
            if (title.isBlank() || title.length() > 80) {
                log.warn(PromptLabels.get("side_quest.014"));
                continue;
            }
            String goal = p.path("goal").asText("").trim();
            if (goal.isBlank() || goal.length() > 200) {
                log.warn(PromptLabels.get("side_quest.015"), title);
                continue;
            }
            ActorView giver = actorReader.find(p.path("giver").asText("")).orElse(null);
            if (giver == null) {
                log.warn(PromptLabels.get("side_quest.016"), p.path("giver").asText(""));
                continue;
            }
            List<String> steps = new ArrayList<>();
            JsonNode stepsNode = p.path("steps");
            if (stepsNode.isArray()) {
                for (JsonNode s : stepsNode) {
                    String text = s.isTextual() ? s.asText("") : s.path("text").asText("");
                    text = text == null ? "" : text.trim();
                    if (text.isBlank()) continue;
                    if (text.length() > 200) text = text.substring(0, 200);
                    steps.add(text);
                    if (steps.size() >= MAX_STEPS) break;
                }
            }
            if (steps.isEmpty()) {
                log.warn(PromptLabels.get("side_quest.017"), title);
                continue;
            }
            Map<String, Object> completion = conditions.parseCondition(p.path("completion"), regions);
            if (completion == null) {
                log.warn(PromptLabels.get("side_quest.018"), title);
                continue;
            }
            if (!conditions.conditionGroundable(st, completion, deltas)) {
                log.warn(PromptLabels.get("side_quest.019"), title, completion);
                continue;
            }
            String successResult = p.path("successResult").asText("").trim();
            if (successResult.isBlank() || successResult.length() > 300) {
                log.warn(PromptLabels.get("side_quest.020"), title);
                continue;
            }
            String failureResult = p.path("failureResult").asText("").trim();
            if (failureResult.isBlank()) failureResult = PromptLabels.get("side_quest.021");
            if (failureResult.length() > 300) failureResult = failureResult.substring(0, 300);
            if (active >= MAX_ACTIVE_QUESTS) {
                log.info(PromptLabels.get("side_quest.022"), MAX_ACTIVE_QUESTS, title);
                continue;
            }
            String normTitle = title.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
            boolean duplicate = quests.values().stream().anyMatch(v -> v instanceof Map<?, ?> m
                    && "active".equals(String.valueOf(m.get("status")))
                    && normTitle.equals(String.valueOf(m.get("title")).toLowerCase(Locale.ROOT).replaceAll("\\s+", "")));
            if (duplicate) {
                log.info(PromptLabels.get("side_quest.023"), title);
                continue;
            }
            String id = nextId("sq_", quests.keySet());
            Map<String, Object> q = new LinkedHashMap<>();
            q.put("id", id);
            q.put("title", title);
            q.put("giver", giver.name());
            q.put("giverId", giver.id());
            q.put("goal", goal);
            q.put("steps", new ArrayList<>(steps));
            q.put("completion", completion);
            q.put("status", "active");
            q.put("result", "");
            q.put("successResult", successResult);
            q.put("failureResult", failureResult);
            q.put("optional", true);
            q.put("createdTurn", turn);
            q.put("updatedTurn", turn);
            int hours = p.path("deadlineHours").asInt(0);
            if (hours > 0) {
                hours = Math.min(240, Math.max(1, hours));
                q.put("deadlineHours", hours);
                q.put("deadlineTotalMinutes", conditions.currentTotalMinutes(st) + hours * 60);
            }
            Map<String, Object> successFlags = conditions.sanitizeFlags(p.path("successFlags"));
            if (!successFlags.isEmpty()) q.put("successFlags", successFlags);
            List<Map<String, Object>> successItems = conditions.sanitizeItems(p.path("successItems"));
            if (!successItems.isEmpty()) q.put("successItems", successItems);
            quests.put(id, q);
            active++;
            added++;
            notices.add(PromptLabels.get("side_quest.024") + title + PromptLabels.get("side_quest.025") + goal + PromptLabels.get("side_quest.010"));
        }
    }

    @SuppressWarnings("unchecked")
    private void evaluateQuests(SaveState st, Map<String, Object> quests, int turn, List<String> notices) {
        int now = conditions.currentTotalMinutes(st);
        for (Object o : quests.values()) {
            if (!(o instanceof Map<?, ?> raw)) continue;
            Map<String, Object> q = (Map<String, Object>) raw;
            if (!"active".equals(String.valueOf(q.get("status")))) continue;
            boolean done = false;
            if (q.get("completion") instanceof Map<?, ?> cm && conditions.conditionMet(st, (Map<String, Object>) cm)) {
                done = true;
                q.put("status", "completed");
                q.put("result", String.valueOf(q.getOrDefault("successResult", PromptLabels.get("side_quest.026"))));
                applySuccessEffects(st, q);
                notices.add(PromptLabels.get("side_quest.027") + q.get("title") + PromptLabels.get("side_quest.028") + q.get("result"));
            } else {
                int deadline = StateData.num(q.get("deadlineTotalMinutes"), 0);
                if (deadline > 0 && now > deadline) {
                    q.put("status", "failed");
                    q.put("result", String.valueOf(q.getOrDefault("failureResult", PromptLabels.get("side_quest.029"))));
                    notices.add(PromptLabels.get("side_quest.030") + q.get("title") + PromptLabels.get("side_quest.028") + q.get("result"));
                }
            }
            if (done || "failed".equals(String.valueOf(q.get("status")))) {
                q.put("updatedTurn", turn);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private void applySuccessEffects(SaveState st, Map<String, Object> q) {
        SaveStateData stateData = SaveStateData.of(st);
        if (q.get("successFlags") instanceof Map<?, ?> fm) {
            Map<String, Object> flags = new LinkedHashMap<>(stateData.flags());
            for (Map.Entry<?, ?> e : fm.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) flags.put(String.valueOf(e.getKey()), e.getValue());
            }
            stateData.flags(flags);
        }
        if (q.get("successItems") instanceof List<?> items) {
            List<Map<String, Object>> inv = new ArrayList<>(stateData.inventory());
            for (Object io : items) {
                if (!(io instanceof Map<?, ?> im)) continue;
                String name = im.get("name") == null ? "" : String.valueOf(im.get("name")).trim();
                int count = StateData.num(im.get("count"), 1);
                if (name.isBlank() || count <= 0) continue;
                Map<String, Object> target = null;
                for (Map<String, Object> slot : inv) {
                    if (name.equals(String.valueOf(slot.get("name")))) { target = slot; break; }
                }
                if (target == null) {
                    target = new LinkedHashMap<>();
                    target.put("name", name);
                    target.put("count", count);
                    inv.add(target);
                } else {
                    target.put("count", StateData.num(target.get("count"), 0) + count);
                }
            }
            stateData.inventory(inv);
        }
    }

    // ================= 工具 =================


    private String nextId(String prefix, Set<String> used) {
        Set<String> keys = new LinkedHashSet<>(used);
        for (int attempt = 0; attempt < 30; attempt++) {
            StringBuilder sb = new StringBuilder(prefix);
            ThreadLocalRandom r = ThreadLocalRandom.current();
            for (int i = 0; i < 8; i++) sb.append(ID_CHARS.charAt(r.nextInt(ID_CHARS.length())));
            if (!keys.contains(sb.toString())) return sb.toString();
        }
        return prefix + System.nanoTime();
    }

    // ================= 上下文 / 玩家可见视图 =================

    @SuppressWarnings("unchecked")
    public String contextBlock(SaveState st) {
        if (st == null) return "";
        Map<String, Object> gates = SaveStateData.of(st).gates();
        Map<String, Object> quests = SaveStateData.of(st).sideQuests();
        if (gates.isEmpty() && quests.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        if (!gates.isEmpty()) {
            sb.append(PromptLabels.get("side_quest.035"));
            for (Object o : gates.values()) {
                if (!(o instanceof Map<?, ?> g)) continue;
                Map<String, Object> req = g.get("requirement") instanceof Map<?, ?> rm ? (Map<String, Object>) rm : Map.of();
                sb.append("- [").append(g.get("status")).append("] ").append(g.get("npc"))
                        .append(PromptLabels.get("side_quest.008")).append(g.get("target")).append(PromptLabels.get("side_quest.009")).append(conditions.conditionText(req)).append(PromptLabels.get("side_quest.036"));
            }
        }
        if (!quests.isEmpty()) {
            List<Map<String, Object>> active = new ArrayList<>();
            List<Map<String, Object>> ended = new ArrayList<>();
            for (Object o : quests.values()) {
                if (!(o instanceof Map<?, ?> q)) continue;
                if ("active".equals(String.valueOf(q.get("status")))) active.add((Map<String, Object>) q);
                else ended.add((Map<String, Object>) q);
            }
            if (!active.isEmpty()) {
                sb.append(PromptLabels.get("side_quest.037"));
                for (Map<String, Object> q : active) {
                    Map<String, Object> comp = q.get("completion") instanceof Map<?, ?> cm ? (Map<String, Object>) cm : Map.of();
                    sb.append("- ").append(q.get("id")).append(PromptLabels.get("side_quest.038")).append(q.get("title")).append(PromptLabels.get("side_quest.039"))
                            .append(q.get("giver")).append(PromptLabels.get("side_quest.040")).append(q.get("goal"))
                            .append(PromptLabels.get("side_quest.041")).append(String.join(PromptLabels.get("side_quest.008"), toStringList(q.get("steps"))))
                            .append(PromptLabels.get("side_quest.042")).append(conditions.conditionText(comp));
                    if (StateData.num(q.get("deadlineHours"), 0) > 0) sb.append(PromptLabels.get("side_quest.043")).append(q.get("deadlineHours")).append(PromptLabels.get("side_quest.044"));
                    sb.append("\n");
                }
            }
            if (!ended.isEmpty()) {
                ended.sort(Comparator.comparingInt(q -> StateData.num(q.get("updatedTurn"), 0)));
                int from = Math.max(0, ended.size() - 5);
                sb.append(PromptLabels.get("side_quest.045"));
                for (int i = from; i < ended.size(); i++) {
                    Map<String, Object> q = ended.get(i);
                    sb.append("- [").append(q.get("status")).append(PromptLabels.get("side_quest.046")).append(q.get("title")).append(PromptLabels.get("side_quest.047"))
                            .append(q.get("result") == null ? "" : q.get("result")).append("\n");
                }
            }
        }
        List<String> notices = SaveStateData.of(st).sideQuestNotices();
        if (!notices.isEmpty()) {
            sb.append(PromptLabels.get("side_quest.048"));
            for (String n : notices) if (!n.isBlank()) sb.append("- ").append(n).append("\n");
        }
        return sb.toString();
    }

    public String narrativeBlock(SaveState st) {
        if (st == null) return "";
        Map<?, ?> quests = SaveStateData.of(st).sideQuests();
        List<Map<String, Object>> active = new ArrayList<>();
        List<Map<String, Object>> ended = new ArrayList<>();
        for (Object o : quests.values()) {
            if (!(o instanceof Map<?, ?> q)) continue;
            if ("active".equals(String.valueOf(q.get("status")))) active.add((Map<String, Object>) q);
            else ended.add((Map<String, Object>) q);
        }
        if (active.isEmpty() && ended.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(PromptLabels.get("side_quest.049"));
        for (Map<String, Object> q : active) {
            sb.append(PromptLabels.get("side_quest.050")).append(q.get("title")).append(PromptLabels.get("side_quest.028")).append(q.get("goal")).append("\n");
        }
        ended.sort(Comparator.comparingInt(q -> StateData.num(q.get("updatedTurn"), 0)));
        for (int i = Math.max(0, ended.size() - 3); i < ended.size(); i++) {
            Map<String, Object> q = ended.get(i);
            sb.append("- ").append(q.get("status")).append(PromptLabels.get("side_quest.034")).append(q.get("title")).append(PromptLabels.get("side_quest.028")).append(q.get("result")).append("\n");
        }
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> publicQuests(SaveState st) {
        if (st == null) return List.of();
        Map<String, Object> quests = SaveStateData.of(st).sideQuests();
        List<Map<String, Object>> list = new ArrayList<>();
        for (Object o : quests.values()) {
            if (!(o instanceof Map<?, ?> q)) continue;
            Map<String, Object> out = new LinkedHashMap<>();
            for (String key : List.of("id", "title", "giver", "goal", "steps", "status", "result", "createdTurn", "updatedTurn", "deadlineHours")) {
                if (q.get(key) != null) out.put(key, q.get(key));
            }
            list.add(out);
        }
        list.sort(Comparator.comparingInt(m -> StateData.num(m.get("createdTurn"), 0)));
        return list;
    }

    private static List<String> toStringList(Object raw) {
        List<String> out = new ArrayList<>();
        if (raw instanceof List<?> l) for (Object o : l) if (o != null) out.add(String.valueOf(o));
        return out;
    }
}
