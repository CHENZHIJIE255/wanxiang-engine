package com.wanxiang.engine.service.character;

import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.service.StateData;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.knowledge.ObserverTextSanitizer;
import com.wanxiang.engine.service.prompt.PromptLabels;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.wanxiang.engine.service.character.CharacterGoalService.GOALS_KEY;
import static com.wanxiang.engine.service.character.CharacterGoalService.NOTICES_KEY;
import static com.wanxiang.engine.service.character.CharacterGoalService.PROPOSALS_KEY;

/** 角色目标/劝说提案的只读查询、玩家视角清洗与上下文渲染。 */
@Service
@RequiredArgsConstructor
class CharacterGoalViewAssembler {

    private final ActorReader actorReader;
    private final KnowledgeService knowledgeService;
    private final ObserverTextSanitizer observerTextSanitizer;

    @SuppressWarnings("unchecked")
    List<Map<String, Object>> allGoals(SaveState st, String actorId) {
        if (st == null || actorId == null || actorId.isBlank()) return List.of();
        Map<String, Object> all = StateData.map(st, GOALS_KEY);
        Object raw = all.get(actorId);
        if (!(raw instanceof List<?> list)) return List.of();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object o : list) if (o instanceof Map<?, ?> m) out.add(new LinkedHashMap<>((Map<String, Object>) m));
        return out;
    }

    List<Map<String, Object>> activeGoals(SaveState st, String actorId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> g : allGoals(st, actorId)) {
            if ("active".equals(str(g.get("status")))) out.add(g);
        }
        out.sort(Comparator.comparingInt(g -> StateData.num(g.get("priority"), 60)));
        // 高优先级在前
        java.util.Collections.reverse(out);
        return out;
    }

    List<Map<String, Object>> pendingProposalsFor(SaveState st, String actorId) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (st == null || actorId == null || actorId.isBlank()) return out;
        Map<String, Object> all = StateData.map(st, PROPOSALS_KEY);
        for (Object o : all.values()) {
            if (!(o instanceof Map<?, ?> m)) continue;
            if (!"pending".equals(str(m.get("status")))) continue;
            if (!actorId.equals(str(m.get("toId")))) continue;
            out.add(publicProposalView((Map<String, Object>) m));
        }
        out.sort(Comparator.comparingInt(p -> StateData.num(p.get("createdTurn"), 0)));
        return out;
    }

    /** 某个角色自己发出的提议（含状态/对方回应/条件），用于让 AI 记得并兑现自己的承诺 */
    List<Map<String, Object>> sentProposalsFor(SaveState st, String actorId) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (st == null || actorId == null || actorId.isBlank()) return out;
        Map<String, Object> all = StateData.map(st, PROPOSALS_KEY);
        for (Object o : all.values()) {
            if (!(o instanceof Map<?, ?> m)) continue;
            if (!actorId.equals(str(m.get("fromId")))) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            for (String key : List.of("id", "from", "fromId", "to", "toId", "topic", "argument", "offer",
                    "suggestedGoal", "suggestedSteps", "evidence", "status", "decision", "condition",
                    "reason", "resolution", "goalId", "createdTurn", "resolvedTurn", "updatedTurn")) {
                if (m.get(key) != null) row.put(key, m.get(key));
            }
            out.add(row);
        }
        out.sort(Comparator.comparingInt(p -> StateData.num(p.get("updatedTurn"),
                StateData.num(p.get("createdTurn"), 0))));
        if (out.size() > 12) out = new ArrayList<>(out.subList(out.size() - 12, out.size()));
        return out;
    }

    /** 最近向目标提出/被目标接受或附条件接受的提议方：下一回合优先选入角色 Agent，让其看到回应并兑现承诺 */
    Set<String> recentProposalSenderIds(SaveState st, String targetId) {
        Set<String> ids = new LinkedHashSet<>();
        if (st == null || targetId == null || targetId.isBlank()) return ids;
        int turn = StateData.turnNo(st);
        Map<String, Object> all = StateData.map(st, PROPOSALS_KEY);
        for (Object o : all.values()) {
            if (!(o instanceof Map<?, ?> m)) continue;
            if (!targetId.equals(str(m.get("toId")))) continue;
            String fromId = str(m.get("fromId"));
            if (fromId.isBlank()) continue;
            String status = str(m.get("status"));
            boolean pending = "pending".equals(status);
            boolean acceptedRecently = ("accepted".equals(status) || "conditional".equals(status))
                    && StateData.num(m.get("resolvedTurn"), 0) >= turn;
            if (pending || acceptedRecently) ids.add(fromId);
        }
        return ids;
    }

    Set<String> pendingProposalTargetIds(SaveState st) {
        Set<String> ids = new LinkedHashSet<>();
        if (st == null) return ids;
        Map<String, Object> all = StateData.map(st, PROPOSALS_KEY);
        for (Object o : all.values()) {
            if (!(o instanceof Map<?, ?> m)) continue;
            if (!"pending".equals(str(m.get("status")))) continue;
            String toId = str(m.get("toId"));
            if (!toId.isBlank()) ids.add(toId);
        }
        return ids;
    }

    Map<String, Object> publicPlayerState(SaveState st) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (st == null) {
            out.put("goals", List.of());
            out.put("pendingProposals", List.of());
            return out;
        }
        String pid = st.getPlayerId() == null ? "" : st.getPlayerId();
        out.put("goals", activeGoals(st, pid));
        List<Map<String, Object>> incoming = new ArrayList<>();
        for (Map<String, Object> p : pendingProposalsFor(st, pid)) incoming.add(proposalViewForPlayer(st, pid, p));
        out.put("pendingProposals", incoming);
        List<Map<String, Object>> outgoing = new ArrayList<>();
        for (Map<String, Object> p : sentProposalsFor(st, pid)) {
            if ("pending".equals(str(p.get("status")))) outgoing.add(proposalViewForPlayer(st, pid, p));
        }
        out.put("outgoingProposals", outgoing);
        return out;
    }

    /** 玩家视角的提议：人名使用主角认知中的称呼，文本去掉主角尚未获知的隐藏真名/秘密 */
    Map<String, Object> proposalViewForPlayer(SaveState st, String playerId, Map<String, Object> p) {
        ActorView observer = actorReader.find(playerId).orElse(null);
        Map<String, Object> out = new LinkedHashMap<>();
        for (String key : List.of("id", "from", "fromId", "to", "toId", "topic", "argument", "offer",
                "suggestedGoal", "suggestedSteps", "evidence", "status", "decision", "condition",
                "reason", "resolution", "goalId", "createdTurn", "resolvedTurn", "updatedTurn")) {
            if (p.get(key) == null) continue;
            Object val = p.get(key);
            if (key.equals("from") || key.equals("to")) {
                Object id = key.equals("from") ? p.get("fromId") : p.get("toId");
                ActorView a = id == null ? null : actorReader.find(String.valueOf(id)).orElse(null);
                String shown = (a != null && observer != null)
                        ? knowledgeService.displayNameForView(observer.id(), a) : String.valueOf(val);
                if (shown == null || shown.isBlank()) shown = String.valueOf(val);
                if (observer != null) shown = observerTextSanitizer.sanitizeForObserverView(st, observer, shown);
                out.put(key, shown);
            } else if (val instanceof String text && observer != null) {
                out.put(key, observerTextSanitizer.sanitizeForObserverView(st, observer, text));
            } else if (val instanceof List<?> list && observer != null) {
                List<Object> cleaned = new ArrayList<>();
                for (Object item : list) {
                    cleaned.add(item instanceof String t ? observerTextSanitizer.sanitizeForObserverView(st, observer, t) : item);
                }
                out.put(key, cleaned);
            } else {
                out.put(key, val);
            }
        }
        return out;
    }

    private Map<String, Object> publicProposalView(Map<String, Object> p) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String key : List.of("id", "from", "fromId", "to", "toId", "topic", "argument", "offer",
                "suggestedGoal", "suggestedSteps", "evidence", "createdTurn")) {
            if (p.get(key) != null) out.put(key, p.get(key));
        }
        out.put("status", str(p.get("status")));
        return out;
    }

    // ================= 上下文 =================

    String contextBlock(SaveState st) {
        if (st == null) return "";
        String playerId = st.getPlayerId() == null ? "" : st.getPlayerId();
        StringBuilder sb = new StringBuilder();
        String pname = playerId.isBlank() ? playerId : actorReader.find(playerId).map(ActorView::name).orElse(playerId);
        List<Map<String, Object>> goals = activeGoals(st, playerId);
        if (!goals.isEmpty()) {
            sb.append(PromptLabels.get("character_goal.040")).append(pname).append(PromptLabels.get("character_goal.041"));
            for (Map<String, Object> g : goals) sb.append("- ").append(goalLine(g)).append("\n");
        }
        List<Map<String, Object>> pending = pendingProposalsFor(st, playerId);
        if (!pending.isEmpty()) {
            sb.append(PromptLabels.get("character_goal.042")).append(pname).append(PromptLabels.get("character_goal.043")).append(pname).append(PromptLabels.get("character_goal.044"));
            for (Map<String, Object> p : pending) {
                sb.append("- [").append(p.get("id")).append("] ").append(p.get("from")).append(PromptLabels.get("character_goal.045")).append(p.get("topic")).append(PromptLabels.get("character_goal.046"))
                        .append(p.get("argument"));
                if (p.get("offer") != null && !String.valueOf(p.get("offer")).isBlank()) sb.append(PromptLabels.get("character_goal.047")).append(p.get("offer"));
                if (p.get("suggestedGoal") != null && !String.valueOf(p.get("suggestedGoal")).isBlank()) sb.append(PromptLabels.get("character_goal.048")).append(p.get("suggestedGoal"));
                sb.append("\n");
            }
        }
        Object noticesObj = st.getData().get(NOTICES_KEY);
        if (noticesObj instanceof List<?> notices && !notices.isEmpty()) {
            sb.append(PromptLabels.get("character_goal.049"));
            for (Object n : notices) if (n != null && !String.valueOf(n).isBlank()) sb.append("- ").append(n).append("\n");
        }
        return sb.toString();
    }

    private String goalLine(Map<String, Object> g) {
        StringBuilder sb = new StringBuilder();
        sb.append("[").append(g.get("id")).append("] ").append(g.get("text"));
        if (g.get("condition") != null && !String.valueOf(g.get("condition")).isBlank()) {
            sb.append(PromptLabels.get("character_goal.036")).append(g.get("condition")).append(PromptLabels.get("character_goal.025"));
        }
        if (g.get("steps") instanceof List<?> steps && !steps.isEmpty()) {
            sb.append(PromptLabels.get("character_goal.050"));
            List<String> parts = new ArrayList<>();
            for (Object s : steps) if (s != null) parts.add(String.valueOf(s));
            sb.append(String.join(PromptLabels.get("character_goal.017"), parts));
        }
        return sb.toString();
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
