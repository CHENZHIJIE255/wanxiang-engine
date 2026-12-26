package com.wanxiang.engine.service.character;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.domain.agent.AgentContribution;
import com.wanxiang.engine.domain.agent.AgentPrivateMessage;
import com.wanxiang.engine.domain.agent.AgentRelation;
import com.wanxiang.engine.domain.agent.CombatInitiation;
import com.wanxiang.engine.domain.agent.GoalUpdate;
import com.wanxiang.engine.domain.agent.InfluenceProposal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.List;

/** 解析角色 Agent 的 JSON 输出为 AgentContribution（纯解析/字段白名单，不做知识判断） */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgentResponseParser {

    private final ObjectMapper om;
    private final ActorReader actorReader;

    public AgentContribution parse(Actor actor, String raw) {
        JsonNode j;
        try {
            j = om.readTree(stripFence(raw));
        } catch (Exception e) {
            log.warn("角色 Agent 输出不是合法 JSON（{}）：{}", actor.getId(), e.getMessage());
            return null;
        }
        if (j == null || !j.isObject()) return null;
        String claimed = j.path("actor").asText("").trim();
        if (!claimed.isBlank()) {
            String resolved = actorReader.find(claimed).map(ActorView::id).orElse(null);
            if (!actor.getId().equals(resolved)) {
                log.warn("角色 Agent 输出 actor 不匹配：期望 {}，得到 {}", actor.getId(), claimed);
                return null;
            }
        }
        String speech = limit(j.path("speech").asText(""), 320);
        String action = limit(j.path("action").asText(""), 220);
        String intent = limit(j.path("intent").asText(""), 80);
        String emotion = limit(j.path("emotion").asText(""), 40);
        String memoryNote = limit(j.path("memoryNote").asText(""), 200);
        List<InfluenceProposal> proposals = parseProposals(j.path("influence_proposals"));
        List<GoalUpdate> goalUpdates = parseGoalUpdates(j.path("goal_updates"));
        List<AgentPrivateMessage> privateMessages = parsePrivateMessages(j.path("private_messages"));
        List<CombatInitiation> combatInitiations = parseCombatInitiations(j.path("combat_initiations"));
        if (speech.isBlank() && action.isBlank() && memoryNote.isBlank() && j.path("relations").isEmpty()
                && proposals.isEmpty() && goalUpdates.isEmpty() && privateMessages.isEmpty()
                && combatInitiations.isEmpty()) return null;

        List<AgentRelation> relations = new ArrayList<>();
        JsonNode rels = j.path("relations");
        if (rels.isMissingNode() && j.path("knowledgeChanges").isArray()) rels = j.path("knowledgeChanges");
        if (rels.isArray()) {
            int count = 0;
            for (JsonNode r : rels) {
                if (!r.isObject()) continue;
                List<String> knownSecretIds = null;
                if (r.path("knownSecretIds").isArray()) {
                    List<String> ids = new ArrayList<>();
                    for (JsonNode x : r.path("knownSecretIds")) if (!x.asText("").isBlank()) ids.add(x.asText(""));
                    if (!ids.isEmpty()) knownSecretIds = ids;
                }
                relations.add(new AgentRelation(
                        null,
                        r.path("subject").asText(""),
                        null,
                        r.path("topic").asText(""),
                        r.path("from").asText(""),
                        r.path("to").asText(""),
                        r.path("attitude").asText(""),
                        r.path("knownAs").asText(""),
                        r.has("knowsIdentity") ? r.path("knowsIdentity").asBoolean(false) : null,
                        r.path("secretId").asText(""),
                        knownSecretIds,
                        r.path("how").asText(""),
                        r.path("confidence").asText(""),
                        r.has("importance") ? r.path("importance").asDouble(0) : null,
                        r.has("keyEvent") ? r.path("keyEvent").asBoolean(false) : null
                ));
                if (++count >= 6) break;
            }
        }
        boolean agendaAdvance = j.path("agendaAdvance").asBoolean(false);
        return new AgentContribution(actor.getId(), actor.getName(),
                nullIfBlank(speech), nullIfBlank(action), nullIfBlank(intent), nullIfBlank(emotion),
                nullIfBlank(memoryNote), relations, agendaAdvance, List.of(), proposals, goalUpdates,
                privateMessages, combatInitiations);
    }

    private List<CombatInitiation> parseCombatInitiations(JsonNode arr) {
        List<CombatInitiation> out = new ArrayList<>();
        if (arr == null || !arr.isArray()) return out;
        for (JsonNode node : arr) {
            if (!node.isObject() || out.size() >= 1) continue;
            List<String> targets = stringList(node.path("targets"), 4);
            if (targets.isEmpty()) continue;
            out.add(new CombatInitiation(
                    targets,
                    stringList(node.path("initiatorAllyIds"), 4),
                    stringList(node.path("targetAllyIds"), 4),
                    limit(node.path("reason").asText("").trim(), 240)));
        }
        return out;
    }

    private static List<String> stringList(JsonNode node, int max) {
        List<String> out = new ArrayList<>();
        if (node == null || node.isMissingNode() || node.isNull()) return out;
        if (node.isTextual()) {
            String value = node.asText("").trim();
            if (!value.isBlank()) out.add(limit(value, 80));
            return out;
        }
        if (!node.isArray()) return out;
        for (JsonNode item : node) {
            if (item != null && item.isTextual()) {
                String value = item.asText("").trim();
                if (!value.isBlank() && out.size() < max && !out.contains(value)) out.add(limit(value, 80));
            }
        }
        return out;
    }

    private List<InfluenceProposal> parseProposals(JsonNode arr) {
        List<InfluenceProposal> out = new ArrayList<>();
        if (arr == null || !arr.isArray()) return out;
        for (JsonNode p : arr) {
            if (!p.isObject() || out.size() >= 2) continue;
            String target = p.path("target").asText("").trim();
            String topic = p.path("topic").asText("").trim();
            String argument = p.path("argument").asText("").trim();
            String offer = p.path("offer").asText("").trim();
            String suggestedGoal = p.path("suggestedGoal").asText("").trim();
            String evidence = p.path("evidence").asText("").trim();
            List<String> steps = null;
            if (p.path("suggestedSteps").isArray()) {
                List<String> parsedSteps = new ArrayList<>();
                for (JsonNode x : p.path("suggestedSteps")) {
                    String s = x.isTextual() ? x.asText("").trim() : x.path("text").asText("").trim();
                    if (!s.isBlank() && parsedSteps.size() < 6) parsedSteps.add(limit(s, 160));
                }
                if (!parsedSteps.isEmpty()) steps = parsedSteps;
            }
            boolean hasContent = !target.isBlank() || !topic.isBlank() || !argument.isBlank()
                    || !offer.isBlank() || !suggestedGoal.isBlank() || !evidence.isBlank()
                    || (steps != null && !steps.isEmpty());
            if (!hasContent) continue;
            out.add(new InfluenceProposal(
                    target, limitOrNull(topic, 200), limitOrNull(argument, 300),
                    limitOrNull(offer, 200), limitOrNull(suggestedGoal, 200),
                    steps, limitOrNull(evidence, 200)));
        }
        return out;
    }

    private List<AgentPrivateMessage> parsePrivateMessages(JsonNode arr) {
        List<AgentPrivateMessage> out = new ArrayList<>();
        if (arr == null || !arr.isArray()) return out;
        for (JsonNode msg : arr) {
            if (!msg.isObject() || out.size() >= 2) continue;
            String to = msg.path("to").asText("").trim();
            String text = msg.path("text").asText("").trim();
            String purpose = msg.path("purpose").asText("").trim();
            Boolean expectsReply = msg.has("expectsReply") ? msg.path("expectsReply").asBoolean(false) : null;
            if (to.isBlank() && text.isBlank() && purpose.isBlank() && !msg.has("expectsReply")) continue;
            out.add(new AgentPrivateMessage(
                    limitOrNull(to, 80), limitOrNull(text, 200), limitOrNull(purpose, 80), expectsReply));
        }
        return out;
    }

    private List<GoalUpdate> parseGoalUpdates(JsonNode arr) {
        List<GoalUpdate> out = new ArrayList<>();
        if (arr == null || !arr.isArray()) return out;
        for (JsonNode u : arr) {
            if (!u.isObject() || out.size() >= 3) continue;
            String proposalId = u.path("proposalId").asText("").trim();
            String decision = u.path("decision").asText("").trim();
            String goalAction = u.path("goalAction").asText("").trim();
            String goalId = u.path("goalId").asText("").trim();
            String newGoal = u.path("newGoal").asText("").trim();
            String condition = u.path("condition").asText("").trim();
            String reason = u.path("reason").asText("").trim();
            List<String> steps = null;
            if (u.path("steps").isArray()) {
                List<String> parsedSteps = new ArrayList<>();
                for (JsonNode x : u.path("steps")) {
                    String s = x.isTextual() ? x.asText("").trim() : x.path("text").asText("").trim();
                    if (!s.isBlank() && parsedSteps.size() < 6) parsedSteps.add(limit(s, 160));
                }
                if (!parsedSteps.isEmpty()) steps = parsedSteps;
            }
            boolean hasContent = !proposalId.isBlank() || !decision.isBlank() || !goalAction.isBlank()
                    || !goalId.isBlank() || !newGoal.isBlank() || !condition.isBlank() || !reason.isBlank()
                    || (steps != null && !steps.isEmpty());
            if (!hasContent) continue;
            out.add(new GoalUpdate(
                    limitOrNull(proposalId, 200), limitOrNull(decision, 200), limitOrNull(goalAction, 200),
                    limitOrNull(goalId, 200), limitOrNull(newGoal, 200), steps,
                    limitOrNull(condition, 200), limitOrNull(reason, 200)));
        }
        return out;
    }

    private static String limitOrNull(String value, int max) {
        if (value == null || value.isBlank()) return null;
        return limit(value, max);
    }

    private static String stripFence(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.startsWith("```")) {
            int first = s.indexOf('\n');
            if (first >= 0) s = s.substring(first + 1);
            if (s.endsWith("```")) s = s.substring(0, s.length() - 3);
        }
        return s.trim();
    }

    private static String nullIfBlank(String s) { return s == null || s.isBlank() ? null : s; }

    private static String limit(String s, int max) {
        if (s == null) return "";
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }
}
