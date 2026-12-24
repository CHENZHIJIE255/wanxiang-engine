package com.wanxiang.engine.service.character;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.PrivateMessageService;
import com.wanxiang.engine.service.StateData;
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

/**
 * 角色近期目标 + 劝说提案（引擎状态机）：
 * - AI1 只能提交 influence_proposals（提案存入 pendingProposals，不直接改别人目标）；
 * - AI2 下一回合收到提案，只能通过 goal_updates 修改自己的目标（接受/有条件接受/拒绝）；
 * - 玩家作为目标时只能由玩家通过决策接口接受/有条件接受/拒绝，AI 不能替玩家决定；
 * - 引擎负责校验归属/数量上限/过期/去重，并把结果注入角色/事实/叙事/审校上下文。
 *
 * 状态全部在 SaveState.data：actorGoals / pendingProposals / goalNotices（随快照回滚，reset 清空）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CharacterGoalService {

    public static final String GOALS_KEY = "actorGoals";
    public static final String PROPOSALS_KEY = "pendingProposals";
    public static final String NOTICES_KEY = "goalNotices";

    public static final int MAX_ACTIVE_GOALS = 4;
    public static final int MAX_PROPOSALS_PER_TURN = 2;
    public static final int MAX_PENDING_PER_TARGET = 3;
    public static final int MAX_PENDING_TOTAL = 30;
    public static final int PROPOSAL_TTL_TURNS = 3;

    private static final String ID_CHARS = "abcdefghijklmnopqrstuvwxyz0123456789";

    private final ActorReader actorReader;
    private final PrivateMessageService privateMessageService;
    private final CharacterGoalViewAssembler viewAssembler;

    // ================= 查询 =================

    public List<Map<String, Object>> allGoals(SaveState st, String actorId) {
        return viewAssembler.allGoals(st, actorId);
    }

    public List<Map<String, Object>> activeGoals(SaveState st, String actorId) {
        return viewAssembler.activeGoals(st, actorId);
    }

    public List<Map<String, Object>> pendingProposalsFor(SaveState st, String actorId) {
        return viewAssembler.pendingProposalsFor(st, actorId);
    }

    /** 某个角色自己发出的提议（含状态/对方回应/条件），用于让 AI 记得并兑现自己的承诺 */
    public List<Map<String, Object>> sentProposalsFor(SaveState st, String actorId) {
        return viewAssembler.sentProposalsFor(st, actorId);
    }

    /** 最近向目标提出/被目标接受或附条件接受的提议方：下一回合优先选入角色 Agent，让其看到回应并兑现承诺 */
    public Set<String> recentProposalSenderIds(SaveState st, String targetId) {
        return viewAssembler.recentProposalSenderIds(st, targetId);
    }

    public Set<String> pendingProposalTargetIds(SaveState st) {
        return viewAssembler.pendingProposalTargetIds(st);
    }

    public Map<String, Object> publicPlayerState(SaveState st) {
        return viewAssembler.publicPlayerState(st);
    }

    // ================= 角色 Agent 输出校验（由 AgentOutputGate 调用） =================

    public List<Map<String, Object>> sanitizeProposals(SaveState st, Actor actor, List<Map<String, Object>> raw) {
        return sanitizeProposals(st, actor == null ? null : actor.getId(), actor == null ? null : actor.getName(), raw);
    }

    public List<Map<String, Object>> sanitizeProposalsView(SaveState st, ActorView actor, List<Map<String, Object>> raw) {
        return sanitizeProposals(st, actor == null ? null : actor.id(), actor == null ? null : actor.name(), raw);
    }

    private List<Map<String, Object>> sanitizeProposals(SaveState st, String actorId, String actorName,
                                                         List<Map<String, Object>> raw) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (st == null || actorId == null || actorName == null || raw == null || raw.isEmpty()) return out;
        SaveStateData stateData = SaveStateData.of(st);
        Map<String, Object> pending = stateData.pendingProposals();
        Set<String> seen = new LinkedHashSet<>();
        for (Object o : pending.values()) {
            if (!(o instanceof Map<?, ?> m)) continue;
            if (!"pending".equals(str(m.get("status"))) || !actorId.equals(str(m.get("fromId")))) continue;
            seen.add(str(m.get("toId")) + "|" + norm(str(m.get("topic"))));
        }
        Map<String, Object> status = stateData.npcStatus();
        for (Map<String, Object> p : raw) {
            if (p == null || out.size() >= MAX_PROPOSALS_PER_TURN) continue;
            String targetRaw = limit(str(p.get("target")), 80);
            if (targetRaw.isBlank()) continue;
            ActorView target = actorReader.find(targetRaw).orElse(null);
            if (target == null || target.kind() != ActorKind.INDIVIDUAL) {
                log.info(PromptLabels.get("character_goal.001"), actorName, targetRaw);
                continue;
            }
            if (target.id().equals(actorId)) {
                log.info(PromptLabels.get("character_goal.002"), actorName);
                continue;
            }
            String targetStatus = str(status.get(target.name()));
            if ("dead".equals(targetStatus) || "captured".equals(targetStatus)) {
                log.info(PromptLabels.get("character_goal.003"), actorName, target.name());
                continue;
            }
            String topic = limit(str(p.get("topic")), 80);
            String suggestedGoal = limit(str(p.get("suggestedGoal")), 160);
            if (topic.isBlank()) topic = limit(suggestedGoal, 80);
            String argument = limit(str(p.get("argument")), 300);
            if (topic.isBlank() || argument.isBlank()) {
                log.info(PromptLabels.get("character_goal.004"), actorName, target.name());
                continue;
            }
            String key = target.id() + "|" + norm(topic);
            if (seen.contains(key)) {
                log.info(PromptLabels.get("character_goal.005"), actorName, target.name(), topic);
                continue;
            }
            seen.add(key);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("targetId", target.id());
            m.put("targetName", target.name());
            m.put("topic", topic);
            m.put("argument", argument);
            m.put("offer", limit(str(p.get("offer")), 200));
            m.put("suggestedGoal", suggestedGoal);
            m.put("suggestedSteps", sanitizeSteps(p.get("suggestedSteps"), 6, 160));
            m.put("evidence", limit(str(p.get("evidence")), 200));
            out.add(m);
        }
        return out;
    }

    public List<Map<String, Object>> sanitizeGoalUpdates(SaveState st, Actor actor, List<Map<String, Object>> raw) {
        return sanitizeGoalUpdates(st, actor == null ? null : actor.getId(), actor == null ? null : actor.getName(), raw);
    }

    public List<Map<String, Object>> sanitizeGoalUpdatesView(SaveState st, ActorView actor, List<Map<String, Object>> raw) {
        return sanitizeGoalUpdates(st, actor == null ? null : actor.id(), actor == null ? null : actor.name(), raw);
    }

    private List<Map<String, Object>> sanitizeGoalUpdates(SaveState st, String actorId, String actorName,
                                                           List<Map<String, Object>> raw) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (st == null || actorId == null || actorName == null || raw == null || raw.isEmpty()) return out;
        Map<String, Object> pending = SaveStateData.of(st).pendingProposals();
        for (Map<String, Object> u : raw) {
            if (u == null || out.size() >= 3) continue;
            String proposalId = limit(str(u.get("proposalId")), 40);
            if (proposalId.isBlank()) continue;
            Object po = pending.get(proposalId);
            if (!(po instanceof Map<?, ?> pm)) {
                log.info(PromptLabels.get("character_goal.006"), actorName, proposalId);
                continue;
            }
            if (!"pending".equals(str(pm.get("status"))) || !actorId.equals(str(pm.get("toId")))) {
                log.info(PromptLabels.get("character_goal.007"), actorName, proposalId);
                continue;
            }
            String decision = normalizeDecision(str(u.get("decision")));
            if (decision == null) {
                log.info(PromptLabels.get("character_goal.008"), actorName, u.get("decision"));
                continue;
            }
            String condition = limit(str(u.get("condition")), 200);
            String reason = limit(str(u.get("reason")), 200);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("proposalId", proposalId);
            m.put("decision", decision);
            if (!reason.isBlank()) m.put("reason", reason);
            if ("rejected".equals(decision)) {
                out.add(m);
                continue;
            }
            if ("conditional".equals(decision) && condition.isBlank()) {
                log.info(PromptLabels.get("character_goal.009"), actorName, proposalId);
                continue;
            }
            String action = str(u.get("goalAction")).toLowerCase(Locale.ROOT);
            if (!List.of("replace", "add", "modify", "none").contains(action)) action = "add";
            if ("none".equals(action)) action = "add";
            String goalId = limit(str(u.get("goalId")), 40);
            String proposalTopic = str(pm.get("topic"));
            String proposalGoal = str(pm.get("suggestedGoal"));
            String newGoal = limit(str(u.get("newGoal")), 160);
            if (newGoal.isBlank()) newGoal = limit(proposalGoal.isBlank() ? proposalTopic : proposalGoal, 160);
            if (newGoal.isBlank()) continue;
            List<String> steps = sanitizeSteps(u.get("steps"), 6, 160);
            if (steps.isEmpty()) steps = sanitizeSteps(pm.get("suggestedSteps"), 6, 160);
            if (steps.isEmpty()) steps = new ArrayList<>(List.of(newGoal));
            if ("conditional".equals(decision)) {
                if (steps.isEmpty() || !condition.equals(steps.get(0))) {
                    List<String> withCond = new ArrayList<>();
                    withCond.add(condition);
                    for (String s : steps) {
                        if (withCond.size() >= 6) break;
                        if (!withCond.contains(s)) withCond.add(s);
                    }
                    steps = withCond;
                }
            }
            m.put("goalAction", action);
            if (!goalId.isBlank()) m.put("goalId", goalId);
            m.put("newGoal", newGoal);
            m.put("steps", steps);
            if (!condition.isBlank()) m.put("condition", condition);
            out.add(m);
        }
        return out;
    }

    // ================= 回合落库 =================

    public void applyAgentOutputs(SaveState st, List<CharacterAgentService.AgentContribution> contributions, int turn) {
        if (st == null) return;
        SaveStateData stateData = SaveStateData.of(st);
        List<String> notices = new ArrayList<>();
        Map<String, Object> pending = new LinkedHashMap<>(stateData.pendingProposals());

        // 1) 先处理对既有提案的回应（目标角色自己决定是否修改自己的目标）
        if (contributions != null) {
            for (CharacterAgentService.AgentContribution c : contributions) {
                if (c == null || c.goalUpdates() == null || c.goalUpdates().isEmpty()) continue;
                for (Map<String, Object> upd : c.goalUpdates()) {
                    resolveProposal(st, pending, str(upd.get("proposalId")), c.actorId(), c.actorName(), upd, turn, notices, false);
                }
            }
        }

        // 2) 再登记本回合新提出的劝说提案
        if (contributions != null) {
            for (CharacterAgentService.AgentContribution c : contributions) {
                if (c == null || c.influenceProposals() == null || c.influenceProposals().isEmpty()) continue;
                int added = 0;
                for (Map<String, Object> p : c.influenceProposals()) {
                    if (added >= MAX_PROPOSALS_PER_TURN) break;
                    String toId = str(p.get("targetId"));
                    String topic = str(p.get("topic"));
                    String argument = str(p.get("argument"));
                    if (toId.isBlank() || topic.isBlank() || argument.isBlank()) continue;
                    if (hasPendingSame(pending, c.actorId(), toId, topic)) {
                        log.info(PromptLabels.get("character_goal.010"), c.actorName(), p.get("targetName"), topic);
                        continue;
                    }
                    if (pendingTargetCount(pending, toId) >= MAX_PENDING_PER_TARGET || pendingCount(pending) >= MAX_PENDING_TOTAL) {
                        log.info(PromptLabels.get("character_goal.011"), c.actorName(), p.get("targetName"), topic);
                        continue;
                    }
                    String id = nextId("prop_", pending.keySet());
                    Map<String, Object> proposal = new LinkedHashMap<>();
                    proposal.put("id", id);
                    proposal.put("from", c.actorName());
                    proposal.put("fromId", c.actorId());
                    proposal.put("to", str(p.get("targetName")));
                    proposal.put("toId", toId);
                    proposal.put("topic", topic);
                    proposal.put("argument", argument);
                    proposal.put("offer", str(p.get("offer")));
                    proposal.put("suggestedGoal", str(p.get("suggestedGoal")));
                    proposal.put("suggestedSteps", new ArrayList<>(sanitizeSteps(p.get("suggestedSteps"), 6, 160)));
                    proposal.put("evidence", str(p.get("evidence")));
                    proposal.put("status", "pending");
                    proposal.put("createdTurn", turn);
                    proposal.put("updatedTurn", turn);
                    pending.put(id, proposal);
                    added++;
                    notices.add(c.actorName() + PromptLabels.get("character_goal.012") + proposal.get("to") + PromptLabels.get("character_goal.013") + topic + PromptLabels.get("character_goal.014"));
                }
            }
        }

        // 3) 过期未回应的提案
        for (Map.Entry<String, Object> en : new ArrayList<>(pending.entrySet())) {
            if (!(en.getValue() instanceof Map<?, ?> raw)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> p = (Map<String, Object>) raw;
            if (!"pending".equals(str(p.get("status")))) continue;
            int created = StateData.num(p.get("createdTurn"), turn);
            if (turn - created >= PROPOSAL_TTL_TURNS) {
                p.put("status", "expired");
                p.put("updatedTurn", turn);
                p.put("resolution", PromptLabels.get("character_goal.015"));
                notices.add(PromptLabels.get("character_goal.016") + p.get("from") + PromptLabels.get("character_goal.017") + p.get("to") + PromptLabels.get("character_goal.018") + p.get("topic") + PromptLabels.get("character_goal.019"));
            }
        }
        trimProposals(pending, turn);
        stateData.pendingProposals(pending);
        stateData.goalNotices(notices);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> resolveProposal(SaveState st, Map<String, Object> pending, String proposalId,
                                               String ownerId, String ownerName, Map<String, Object> update,
                                               int turn, List<String> notices, boolean playerDecided) {
        if (proposalId == null || proposalId.isBlank()) return null;
        Object rawP = pending.get(proposalId);
        if (!(rawP instanceof Map<?, ?> pmRaw)) return null;
        Map<String, Object> p = (Map<String, Object>) pmRaw;
        if (!"pending".equals(str(p.get("status"))) || !ownerId.equals(str(p.get("toId")))) return null;
        String decision = normalizeDecision(str(update.get("decision")));
        if (decision == null) return null;
        String reason = limit(str(update.get("reason")), 200);
        String condition = limit(str(update.get("condition")), 200);
        if ("conditional".equals(decision) && condition.isBlank()) return null;
        String fromName = str(p.get("from"));
        String topic = str(p.get("topic"));

        if ("rejected".equals(decision)) {
            p.put("status", "rejected");
            p.put("decision", "rejected");
            p.put("resolvedTurn", turn);
            p.put("updatedTurn", turn);
            if (!reason.isBlank()) p.put("reason", reason);
            p.put("resolution", reason.isBlank() ? PromptLabels.get("character_goal.020") : PromptLabels.get("character_goal.021") + reason);
            pending.put(proposalId, p);
            notices.add(ownerName + PromptLabels.get("character_goal.022") + fromName + PromptLabels.get("character_goal.023") + topic + PromptLabels.get("character_goal.019") + (reason.isBlank() ? "" : PromptLabels.get("character_goal.024") + reason + PromptLabels.get("character_goal.025")));
            return null;
        }

        String action = str(update.get("goalAction")).toLowerCase(Locale.ROOT);
        if (action.isBlank() || "none".equals(action)) action = "add";
        if (!List.of("replace", "add", "modify").contains(action)) action = "add";
        String goalId = limit(str(update.get("goalId")), 40);
        String newGoal = limit(str(update.get("newGoal")), 160);
        if (newGoal.isBlank()) newGoal = limit(str(p.get("suggestedGoal")).isBlank() ? topic : str(p.get("suggestedGoal")), 160);
        if (newGoal.isBlank()) return null;
        List<String> steps = sanitizeSteps(update.get("steps"), 6, 160);
        if (steps.isEmpty()) steps = sanitizeSteps(p.get("suggestedSteps"), 6, 160);
        if (steps.isEmpty()) steps = new ArrayList<>(List.of(newGoal));
        if ("conditional".equals(decision)) {
            List<String> withCond = new ArrayList<>();
            withCond.add(condition);
            for (String s : steps) {
                if (withCond.size() >= 6) break;
                if (!withCond.contains(s)) withCond.add(s);
            }
            steps = withCond;
        }

        SaveStateData stateData = SaveStateData.of(st);
        Map<String, Object> allGoals = new LinkedHashMap<>(stateData.actorGoals());
        List<Map<String, Object>> goals = new ArrayList<>();
        Object rawGoals = allGoals.get(ownerId);
        if (rawGoals instanceof List<?> list) {
            for (Object o : list) if (o instanceof Map<?, ?> m) goals.add(new LinkedHashMap<>((Map<String, Object>) m));
        }
        allGoals.put(ownerId, goals);
        List<Map<String, Object>> active = new ArrayList<>();
        for (Map<String, Object> g : goals) if ("active".equals(str(g.get("status")))) active.add(g);
        Map<String, Object> existing = null;
        if (!goalId.isBlank()) {
            for (Map<String, Object> g : active) {
                if (goalId.equals(str(g.get("id")))) { existing = g; break; }
            }
        }
        if (existing == null && !"add".equals(action)) {
            String match = str(p.get("suggestedGoal")).isBlank() ? topic : str(p.get("suggestedGoal"));
            for (Map<String, Object> g : active) {
                String gt = str(g.get("text"));
                if (!gt.isBlank() && (gt.equals(match) || gt.contains(topic) || topic.contains(gt))) {
                    existing = g;
                    break;
                }
            }
        }
        if (existing == null && active.size() >= MAX_ACTIVE_GOALS) {
            p.put("status", "rejected");
            p.put("decision", "rejected");
            p.put("resolvedTurn", turn);
            p.put("updatedTurn", turn);
            p.put("resolution", PromptLabels.get("character_goal.026") + MAX_ACTIVE_GOALS + PromptLabels.get("character_goal.027"));
            pending.put(proposalId, p);
            notices.add(ownerName + PromptLabels.get("character_goal.028") + fromName + PromptLabels.get("character_goal.023") + topic + PromptLabels.get("character_goal.029"));
            return null;
        }
        Map<String, Object> goal;
        if (existing != null) {
            existing.put("text", newGoal);
            existing.put("steps", new ArrayList<>(steps));
            existing.put("condition", condition);
            existing.put("reason", reason);
            existing.put("source", "proposal");
            existing.put("proposalId", proposalId);
            existing.put("updatedTurn", turn);
            if (existing.get("ownerName") == null || str(existing.get("ownerName")).isBlank()) existing.put("ownerName", ownerName);
            goal = existing;
        } else {
            goal = new LinkedHashMap<>();
            String gid = "goal_" + randomSuffix();
            Set<String> used = new LinkedHashSet<>();
            for (Map<String, Object> g : goals) if (g.get("id") != null) used.add(String.valueOf(g.get("id")));
            if (used.contains(gid)) gid = nextId("goal_", used);
            goal.put("id", gid);
            goal.put("ownerId", ownerId);
            goal.put("ownerName", ownerName);
            goal.put("text", newGoal);
            goal.put("steps", new ArrayList<>(steps));
            goal.put("condition", condition);
            goal.put("status", "active");
            goal.put("priority", 60);
            goal.put("source", "proposal");
            goal.put("proposalId", proposalId);
            goal.put("reason", reason);
            goal.put("createdTurn", turn);
            goal.put("updatedTurn", turn);
            goals.add(goal);
        }
        p.put("status", "conditional".equals(decision) ? "conditional" : "accepted");
        p.put("decision", decision);
        p.put("resolvedTurn", turn);
        p.put("updatedTurn", turn);
        p.put("goalId", goal.get("id"));
        if (!condition.isBlank()) p.put("condition", condition);
        if (!reason.isBlank()) p.put("reason", reason);
        p.put("resolution", ("conditional".equals(decision) ? PromptLabels.get("character_goal.030") : PromptLabels.get("character_goal.031")) + (condition.isBlank() ? "" : PromptLabels.get("character_goal.032") + condition));
        pending.put(proposalId, p);
        notices.add(ownerName + ("conditional".equals(decision) ? PromptLabels.get("character_goal.033") : PromptLabels.get("character_goal.034")) + fromName + PromptLabels.get("character_goal.023") + topic
                + PromptLabels.get("character_goal.035") + newGoal + PromptLabels.get("character_goal.019") + (condition.isBlank() ? "" : PromptLabels.get("character_goal.036") + condition + PromptLabels.get("character_goal.025")));
        stateData.actorGoals(allGoals);
        log.info(PromptLabels.get("character_goal.037"), ownerName, ownerId,
                "conditional".equals(decision) ? PromptLabels.get("character_goal.038") : PromptLabels.get("character_goal.039"), newGoal, goal.get("id"));
        return goal;
    }

    /** 玩家向 AI 角色发出劝说提议：只保存 pending 提案，下一回合由目标 AI 自己决定是否修改它的目标 */
    public Map<String, Object> submitPlayerProposal(SaveState st, Map<String, Object> body) {
        if (st == null) throw new IllegalStateException("No save found");
        SaveStateData stateData = SaveStateData.of(st);
        String playerId = st.getPlayerId() == null ? "" : st.getPlayerId();
        ActorView player = actorReader.find(playerId).orElse(null);
        if (player == null) throw new IllegalStateException("Protagonist character not found");
        Map<String, Object> req = body == null ? Map.of() : body;
        String targetRaw = limit(str(req.get("target")), 80);
        if (targetRaw.isBlank()) throw new IllegalArgumentException("target is required");
        ActorView target = actorReader.find(targetRaw).orElse(null);
        if (target == null || target.kind() != ActorKind.INDIVIDUAL) {
            throw new IllegalArgumentException("Target character not found: " + targetRaw);
        }
        if (target.id().equals(playerId)) throw new IllegalArgumentException("Cannot send a proposal to yourself");
        if (target.control() != com.wanxiang.engine.domain.shared.Control.AI) {
            throw new IllegalArgumentException("Proposal target must be an AI character: " + target.name());
        }
        String statusVal = str(stateData.npcStatus().get(target.name()));
        if ("dead".equals(statusVal) || "captured".equals(statusVal) || "left".equals(statusVal)) {
            throw new IllegalArgumentException("Target character is not available: " + target.name());
        }
        if (!privateMessageService.isContactable(st, target.id())) {
            throw new IllegalArgumentException("Target character is not a known contact: " + target.name());
        }
        String topic = limit(str(req.get("topic")), 80);
        String suggestedGoal = limit(str(req.get("suggestedGoal")), 160);
        String argument = limit(str(req.get("argument")), 300);
        if (argument.isBlank()) throw new IllegalArgumentException("argument is required");
        if (topic.isBlank()) topic = limit(suggestedGoal, 80);
        if (topic.isBlank()) throw new IllegalArgumentException("topic or suggestedGoal is required");
        String offer = limit(str(req.get("offer")), 200);
        String evidence = limit(str(req.get("evidence")), 200);
        List<String> suggestedSteps = sanitizeSteps(req.get("suggestedSteps"), 6, 160);
        Map<String, Object> pending = new LinkedHashMap<>(stateData.pendingProposals());
        if (hasPendingSame(pending, playerId, target.id(), topic)) {
            throw new IllegalArgumentException("A pending proposal with the same topic already exists");
        }
        if (pendingTargetCount(pending, target.id()) >= MAX_PENDING_PER_TARGET
                || pendingCount(pending) >= MAX_PENDING_TOTAL) {
            throw new IllegalArgumentException("Too many pending proposals; wait for a response first");
        }
        int turn = stateData.turnNo() + 1;
        String id = nextId("prop_", pending.keySet());
        Map<String, Object> proposal = new LinkedHashMap<>();
        proposal.put("id", id);
        proposal.put("from", player.name());
        proposal.put("fromId", playerId);
        proposal.put("to", target.name());
        proposal.put("toId", target.id());
        proposal.put("topic", topic);
        proposal.put("argument", argument);
        proposal.put("offer", offer);
        proposal.put("suggestedGoal", suggestedGoal);
        proposal.put("suggestedSteps", new ArrayList<>(suggestedSteps));
        proposal.put("evidence", evidence);
        proposal.put("status", "pending");
        proposal.put("source", "player");
        proposal.put("createdTurn", turn);
        proposal.put("updatedTurn", turn);
        pending.put(id, proposal);
        stateData.pendingProposals(pending);
        List<String> notices = new ArrayList<>();
        notices.add(player.name() + PromptLabels.get("character_goal.012") + target.name()
                + PromptLabels.get("character_goal.013") + topic + PromptLabels.get("character_goal.014"));
        stateData.goalNotices(notices);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sent", true);
        out.put("proposal", viewAssembler.proposalViewForPlayer(st, playerId, proposal));
        out.putAll(viewAssembler.publicPlayerState(st));
        return out;
    }

    /** 玩家对提案做决定：只允许修改玩家自己的目标；由控制器在 turnLock 内调用并保存 */
    @SuppressWarnings("unchecked")
    public Map<String, Object> decidePlayerProposal(SaveState st, String proposalId, Map<String, Object> body) {
        if (st == null) throw new IllegalStateException("No save found");
        SaveStateData stateData = SaveStateData.of(st);
        String playerId = st.getPlayerId();
        ActorView player = playerId == null ? null : actorReader.find(playerId).orElse(null);
        if (player == null) throw new IllegalStateException("Protagonist character not found");
        Map<String, Object> pending = new LinkedHashMap<>(stateData.pendingProposals());
        Object raw = pending.get(proposalId);
        if (!(raw instanceof Map<?, ?> pm) || !"pending".equals(str(pm.get("status")))
                || !playerId.equals(str(pm.get("toId")))) {
            throw new IllegalArgumentException("Proposal not found or already resolved: " + proposalId);
        }
        String decision = normalizeDecision(str(body == null ? "" : body.get("decision")));
        if (decision == null) throw new IllegalArgumentException("decision must be accepted, conditional or rejected");
        String condition = limit(str(body == null ? "" : body.get("condition")), 200);
        if ("conditional".equals(decision) && condition.isBlank()) throw new IllegalArgumentException("condition is required for conditional decision");
        String reason = limit(str(body == null ? "" : body.get("reason")), 200);
        Map<String, Object> update = new LinkedHashMap<>();
        update.put("proposalId", proposalId);
        update.put("decision", decision);
        update.put("condition", condition);
        update.put("reason", reason);
        update.put("goalAction", "replace");
        String proposalTopic = str(pm.get("topic"));
        String proposalGoal = str(pm.get("suggestedGoal"));
        update.put("newGoal", proposalGoal.isBlank() ? proposalTopic : proposalGoal);
        update.put("goalId", "");
        List<String> notices = new ArrayList<>();
        int turn = stateData.turnNo() + 1;
        Map<String, Object> goal = resolveProposal(st, pending, proposalId, playerId, player.name(), update, turn, notices, true);
        stateData.pendingProposals(pending);
        stateData.goalNotices(notices);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("decided", true);
        out.put("proposalId", proposalId);
        out.put("decision", decision);
        if (goal != null) out.put("goal", goal);
        out.putAll(viewAssembler.publicPlayerState(st));
        return out;
    }

    // ================= 上下文 =================

    public String contextBlock(SaveState st) {
        return viewAssembler.contextBlock(st);
    }

    // ================= 工具 =================

    private static String normalizeDecision(String raw) {
        return switch (raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT)) {
            case "accept", "accepted", "yes", "agree", "agreed" -> "accepted";
            case "conditional", "condition", "conditionally" -> "conditional";
            case "reject", "rejected", "refuse", "refused", "no" -> "rejected";
            default -> null;
        };
    }

    private static List<String> sanitizeSteps(Object raw, int maxSteps, int maxLen) {
        List<String> out = new ArrayList<>();
        if (raw instanceof List<?> list) {
            for (Object o : list) {
                if (o == null) continue;
                String s = limit(String.valueOf(o).trim(), maxLen);
                if (s.isBlank() || out.contains(s)) continue;
                out.add(s);
                if (out.size() >= maxSteps) break;
            }
        } else if (raw instanceof String s) {
            for (String part : s.split(PromptLabels.get("character_goal.051"))) {
                String t = limit(part.trim(), maxLen);
                if (t.isBlank() || out.contains(t)) continue;
                out.add(t);
                if (out.size() >= maxSteps) break;
            }
        }
        return out;
    }

    private static boolean hasPendingSame(Map<String, Object> pending, String fromId, String toId, String topic) {
        String nt = norm(topic);
        for (Object o : pending.values()) {
            if (!(o instanceof Map<?, ?> m)) continue;
            if (!"pending".equals(str(m.get("status")))) continue;
            if (fromId.equals(str(m.get("fromId"))) && toId.equals(str(m.get("toId")))
                    && nt.equals(norm(str(m.get("topic"))))) return true;
        }
        return false;
    }

    private static int pendingTargetCount(Map<String, Object> pending, String toId) {
        int count = 0;
        for (Object o : pending.values()) {
            if (o instanceof Map<?, ?> m && "pending".equals(str(m.get("status"))) && toId.equals(str(m.get("toId")))) count++;
        }
        return count;
    }

    private static int pendingCount(Map<String, Object> pending) {
        int count = 0;
        for (Object o : pending.values()) {
            if (o instanceof Map<?, ?> m && "pending".equals(str(m.get("status")))) count++;
        }
        return count;
    }

    private static void trimProposals(Map<String, Object> pending, int turn) {
        if (pending.size() <= 80) return;
        List<Map.Entry<String, Object>> resolved = new ArrayList<>();
        for (Map.Entry<String, Object> en : pending.entrySet()) {
            if (en.getValue() instanceof Map<?, ?> m && !"pending".equals(str(m.get("status")))) resolved.add(en);
        }
        resolved.sort(Comparator.comparingInt(e -> {
            Object v = e.getValue();
            return v instanceof Map<?, ?> m ? StateData.num(m.get("updatedTurn"), StateData.num(m.get("createdTurn"), 0)) : 0;
        }));
        for (int i = 0; i < resolved.size() && pending.size() > 60; i++) {
            pending.remove(resolved.get(i).getKey());
        }
    }

    private static String nextId(String prefix, Set<String> used) {
        Set<String> keys = used == null ? Set.of() : used;
        for (int attempt = 0; attempt < 40; attempt++) {
            String id = prefix + randomSuffix();
            if (!keys.contains(id)) return id;
        }
        return prefix + System.nanoTime();
    }

    private static String randomSuffix() {
        StringBuilder sb = new StringBuilder();
        java.util.concurrent.ThreadLocalRandom r = java.util.concurrent.ThreadLocalRandom.current();
        for (int i = 0; i < 8; i++) sb.append(ID_CHARS.charAt(r.nextInt(ID_CHARS.length())));
        return sb.toString();
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static String limit(String s, int max) {
        if (s == null) return "";
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }
}
