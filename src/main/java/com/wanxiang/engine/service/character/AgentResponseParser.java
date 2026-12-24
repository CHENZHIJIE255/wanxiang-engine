package com.wanxiang.engine.service.character;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 解析角色 Agent 的 JSON 输出为 AgentContribution（纯解析/字段白名单，不做知识判断） */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgentResponseParser {

    private final ObjectMapper om;
    private final ActorReader actorReader;

    public CharacterAgentService.AgentContribution parse(Actor actor, String raw) {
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
        List<Map<String, Object>> proposals = parseProposals(j.path("influence_proposals"));
        List<Map<String, Object>> goalUpdates = parseGoalUpdates(j.path("goal_updates"));
        List<Map<String, Object>> privateMessages = parsePrivateMessages(j.path("private_messages"));
        if (speech.isBlank() && action.isBlank() && memoryNote.isBlank() && j.path("relations").isEmpty()
                && proposals.isEmpty() && goalUpdates.isEmpty() && privateMessages.isEmpty()) return null;

        List<Map<String, Object>> relations = new ArrayList<>();
        JsonNode rels = j.path("relations");
        if (rels.isMissingNode() && j.path("knowledgeChanges").isArray()) rels = j.path("knowledgeChanges");
        if (rels.isArray()) {
            int count = 0;
            for (JsonNode r : rels) {
                if (!r.isObject()) continue;
                Map<String, Object> m = new LinkedHashMap<>();
                for (String[] pair : new String[][]{
                        {"subjectRaw", "subject"}, {"topic", "topic"}, {"from", "from"}, {"to", "to"},
                        {"attitude", "attitude"}, {"knownAs", "knownAs"}, {"how", "how"},
                        {"secretId", "secretId"}, {"confidence", "confidence"}}) {
                    String v = r.path(pair[1]).asText("").trim();
                    if (!v.isBlank()) m.put(pair[0], v);
                }
                if (r.has("knowsIdentity")) m.put("knowsIdentity", r.path("knowsIdentity").asBoolean(false));
                if (r.has("importance")) m.put("importance", r.path("importance").asDouble(0));
                if (r.has("keyEvent")) m.put("keyEvent", r.path("keyEvent").asBoolean(false));
                if (r.path("knownSecretIds").isArray()) {
                    List<String> ids = new ArrayList<>();
                    for (JsonNode x : r.path("knownSecretIds")) if (!x.asText("").isBlank()) ids.add(x.asText(""));
                    if (!ids.isEmpty()) m.put("knownSecretIds", ids);
                }
                relations.add(m);
                if (++count >= 6) break;
            }
        }
        boolean agendaAdvance = j.path("agendaAdvance").asBoolean(false);
        return new CharacterAgentService.AgentContribution(actor.getId(), actor.getName(),
                nullIfBlank(speech), nullIfBlank(action), nullIfBlank(intent), nullIfBlank(emotion),
                nullIfBlank(memoryNote), relations, agendaAdvance, List.of(), proposals, goalUpdates, privateMessages);
    }

    private List<Map<String, Object>> parseProposals(JsonNode arr) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (arr == null || !arr.isArray()) return out;
        for (JsonNode p : arr) {
            if (!p.isObject() || out.size() >= 2) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            for (String key : new String[]{"target", "topic", "argument", "offer", "suggestedGoal", "evidence"}) {
                String v = p.path(key).asText("").trim();
                if (!v.isBlank()) m.put(key, key.equals("argument") ? limit(v, 300) : limit(v, 200));
            }
            if (p.path("suggestedSteps").isArray()) {
                List<String> steps = new ArrayList<>();
                for (JsonNode x : p.path("suggestedSteps")) {
                    String s = x.isTextual() ? x.asText("").trim() : x.path("text").asText("").trim();
                    if (!s.isBlank() && steps.size() < 6) steps.add(limit(s, 160));
                }
                if (!steps.isEmpty()) m.put("suggestedSteps", steps);
            }
            if (!m.isEmpty()) out.add(m);
        }
        return out;
    }

    private List<Map<String, Object>> parsePrivateMessages(JsonNode arr) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (arr == null || !arr.isArray()) return out;
        for (JsonNode msg : arr) {
            if (!msg.isObject() || out.size() >= 2) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            for (String key : new String[]{"to", "text", "purpose"}) {
                String v = msg.path(key).asText("").trim();
                if (!v.isBlank()) m.put(key, limit(v, "text".equals(key) ? 200 : 80));
            }
            if (msg.has("expectsReply")) m.put("expectsReply", msg.path("expectsReply").asBoolean(false));
            if (!m.isEmpty()) out.add(m);
        }
        return out;
    }

    private List<Map<String, Object>> parseGoalUpdates(JsonNode arr) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (arr == null || !arr.isArray()) return out;
        for (JsonNode u : arr) {
            if (!u.isObject() || out.size() >= 3) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            for (String key : new String[]{"proposalId", "decision", "goalAction", "goalId", "newGoal", "condition", "reason"}) {
                String v = u.path(key).asText("").trim();
                if (!v.isBlank()) m.put(key, limit(v, 200));
            }
            if (u.path("steps").isArray()) {
                List<String> steps = new ArrayList<>();
                for (JsonNode x : u.path("steps")) {
                    String s = x.isTextual() ? x.asText("").trim() : x.path("text").asText("").trim();
                    if (!s.isBlank() && steps.size() < 6) steps.add(limit(s, 160));
                }
                if (!steps.isEmpty()) m.put("steps", steps);
            }
            if (!m.isEmpty()) out.add(m);
        }
        return out;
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
