package com.wanxiang.engine.service.character;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.entity.Actor;
import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.repo.ActorRepo;
import com.wanxiang.engine.service.PrivateMessageService;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.knowledge.KnowledgeValidator;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.secret.SecretClaimService;
import com.wanxiang.engine.service.secret.SecretMatcher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 角色 Agent 输出闸门：
 * 1) 关系变化必须能被本角色证据支撑；
 * 2) 硬拦截未授权秘密/真名/未解锁事实；
 * 3) 同回合并行输出使用临时可引用集合迭代放行（A 先公开说出秘密 → B 同回合引用不被误拦）。
 * 纯确定性校验，不调用 LLM、不写数据库。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgentOutputGate {

    private final KnowledgeService knowledgeService;
    private final KnowledgeValidator knowledgeValidator;
    private final ActorReader actorReader;
    private final ActorRepo actorRepo;
    private final CharacterGoalService characterGoalService;
    private final SecretClaimService secretClaimService;
    private final PrivateMessageService privateMessageService;

    private record PendingAgent(CharacterAgentService.AgentContribution contribution, Actor actor,
                                Set<String> exposedNow, List<Map<String, Object>> relations,
                                Set<String> learnedNow, List<Map<String, Object>> proposals,
                                List<Map<String, Object>> goalUpdates,
                                List<Map<String, Object>> privateMessages) {}

    public List<CharacterAgentService.AgentContribution> validate(SaveState st,
                                                                  List<CharacterAgentService.AgentContribution> parsed,
                                                                  JsonNode baseFacts, String playerInput) {
        List<PendingAgent> pending = new ArrayList<>();
        if (parsed != null) {
            for (CharacterAgentService.AgentContribution c : parsed) {
                Actor actor = actorRepo.findById(c.actorId()).orElse(null);
                if (actor == null) continue;
                boolean hearsPlayer = KnowledgeService.perceivesPlayerActionFully(actor, st.getPlayerId(), baseFacts);
                String factsOnly = factsEvidenceFor(actor, baseFacts);
                String observerBase = (factsOnly + (hearsPlayer ? " " + nullToEmpty(playerInput) : "")).trim();
                String ownText = nullToEmpty(c.speech()) + " " + nullToEmpty(c.action());
                String claimFreeBase = (factsOnly + " " + ownText).trim();
                Set<String> exposedNow = exposedSecretIds(st, actor, observerBase);
                List<Map<String, Object>> rels = validateRelations(st, c.actorId(), c.relations(),
                        (observerBase + " " + ownText).trim(), observerBase, claimFreeBase);
                Set<String> learnedNow = learnedSecretIds(rels);
                List<Map<String, Object>> proposals = validateProposals(st, actor, c.influenceProposals());
                List<Map<String, Object>> goalUpdates = characterGoalService.sanitizeGoalUpdates(st, actor, c.goalUpdates());
                List<Map<String, Object>> privateMessages = validatePrivateMessages(st, actor, c.privateMessages());
                pending.add(new PendingAgent(c, actor, exposedNow, rels, learnedNow, proposals, goalUpdates, privateMessages));
            }
        }

        List<CharacterAgentService.AgentContribution> accepted = new ArrayList<>();
        Set<String> temporaryCitable = new LinkedHashSet<>();
        while (!pending.isEmpty()) {
            boolean progressed = false;
            Iterator<PendingAgent> it = pending.iterator();
            while (it.hasNext()) {
                PendingAgent p = it.next();
                Set<String> authorizedNow = new LinkedHashSet<>(p.exposedNow());
                authorizedNow.addAll(p.learnedNow());
                authorizedNow.addAll(temporaryCitable);
                List<String> leaks = knowledgeValidator.checkAgentOutput(st, p.actor(), checkText(p.contribution()), authorizedNow);
                if (!leaks.isEmpty()) continue;
                it.remove();
                progressed = true;
                CharacterAgentService.AgentContribution c = p.contribution();
                accepted.add(new CharacterAgentService.AgentContribution(c.actorId(), c.actorName(), c.speech(), c.action(),
                        c.intent(), c.emotion(), c.memoryNote(), p.relations(), c.agendaAdvance(),
                        new ArrayList<>(authorizedNow), p.proposals(), p.goalUpdates(), p.privateMessages()));
                Set<String> publicSecrets = SecretMatcher.matchedSecretIds(
                        nullToEmpty(c.speech()) + " " + nullToEmpty(c.action()), knowledgeService.allSecretDescriptors());
                if (!publicSecrets.isEmpty()) temporaryCitable.addAll(publicSecrets);
            }
            if (!progressed) {
                for (PendingAgent p : pending) {
                    Set<String> authorizedNow = new LinkedHashSet<>(p.exposedNow());
                    authorizedNow.addAll(p.learnedNow());
                    authorizedNow.addAll(temporaryCitable);
                    List<String> leaks = knowledgeValidator.checkAgentOutput(st, p.actor(), checkText(p.contribution()), authorizedNow);
                    log.warn("角色 Agent 输出被硬拦截（{}）：{}", p.contribution().actorId(), String.join("；", leaks));
                }
                break;
            }
        }
        return accepted;
    }

    /** 从该角色本回合听到/看到的证据中识别已暴露给其的秘密（排除已知/自有） */
    private Set<String> exposedSecretIds(SaveState st, Actor observer, String observerEvidence) {
        Set<String> out = new LinkedHashSet<>();
        if (observer == null || observerEvidence == null || observerEvidence.isBlank()) return out;
        Set<String> already = knowledgeService.authorizedSecretIds(observer.getId(), st);
        Set<String> matched = SecretMatcher.matchedSecretIds(observerEvidence, knowledgeService.allSecretDescriptors());
        for (String sid : matched) {
            if (already.contains(sid)) continue;
            Map<String, Object> sec = knowledgeService.findSecret(sid);
            if (sec != null && observer.getId().equals(String.valueOf(sec.get("ownerId")))) continue;
            out.add(sid);
        }
        return out;
    }

    /** 某个角色能用于认知校验的证据文本：只取 perceived_by 包含自己的 fact（partial 只取可观察部分） */
    private String factsEvidenceFor(Actor observer, JsonNode facts) {
        StringBuilder sb = new StringBuilder();
        if (facts != null && facts.isArray()) {
            for (JsonNode f : facts) {
                if (!KnowledgeService.perceivesFact(observer, f)) continue;
                if ("partial".equals(f.path("visible").asText("full"))) {
                    sb.append(f.path("player_sees").asText("")).append(' ');
                } else {
                    sb.append(f.path("name").asText("")).append(' ')
                      .append(f.path("did").asText("")).append(' ')
                      .append(f.path("result").asText("")).append(' ');
                }
            }
        }
        return sb.toString().trim();
    }

    private Set<String> learnedSecretIds(List<Map<String, Object>> relations) {
        Set<String> out = new LinkedHashSet<>();
        if (relations == null) return out;
        for (Map<String, Object> r : relations) {
            if ("learned_secret".equals(String.valueOf(r.get("topic"))) && r.get("secretId") != null) {
                out.add(String.valueOf(r.get("secretId")));
            }
        }
        return out;
    }

    private String checkText(CharacterAgentService.AgentContribution c) {
        StringBuilder sb = new StringBuilder(String.join("\n", nullToEmpty(c.speech()), nullToEmpty(c.action()),
                nullToEmpty(c.intent()), nullToEmpty(c.memoryNote())));
        if (c.influenceProposals() != null) {
            for (Map<String, Object> p : c.influenceProposals()) {
                if (p == null) continue;
                sb.append("\n").append(nullToEmpty(str(p.get("topic"))))
                        .append(" ").append(nullToEmpty(str(p.get("argument"))))
                        .append(" ").append(nullToEmpty(str(p.get("offer"))))
                        .append(" ").append(nullToEmpty(str(p.get("suggestedGoal"))));
                if (p.get("suggestedSteps") instanceof List<?> steps) {
                    for (Object s : steps) sb.append(" ").append(s == null ? "" : String.valueOf(s));
                }
            }
        }
        if (c.goalUpdates() != null) {
            for (Map<String, Object> u : c.goalUpdates()) {
                if (u == null) continue;
                sb.append("\n").append(nullToEmpty(str(u.get("newGoal"))))
                        .append(" ").append(nullToEmpty(str(u.get("condition"))))
                        .append(" ").append(nullToEmpty(str(u.get("reason"))));
                if (u.get("steps") instanceof List<?> steps) {
                    for (Object s : steps) sb.append(" ").append(s == null ? "" : String.valueOf(s));
                }
            }
        }
        if (c.privateMessages() != null) {
            for (Map<String, Object> pm : c.privateMessages()) {
                if (pm == null) continue;
                sb.append("\n").append(nullToEmpty(str(pm.get("text"))));
            }
        }
        return sb.toString();
    }

    private List<Map<String, Object>> validateProposals(SaveState st, Actor actor, List<Map<String, Object>> raw) {
        List<Map<String, Object>> safe = characterGoalService.sanitizeProposals(st, actor, raw);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> p : safe) {
            Object toId = p.get("targetId");
            ActorView target = toId == null ? null : actorReader.find(String.valueOf(toId)).orElse(null);
            if (target == null) continue;
            StringBuilder text = new StringBuilder();
            for (String key : List.of("topic", "argument", "offer", "suggestedGoal", "evidence")) {
                if (p.get(key) != null) text.append(' ').append(p.get(key));
            }
            if (p.get("suggestedSteps") instanceof List<?> steps) {
                for (Object s : steps) text.append(' ').append(s);
            }
            List<String> leaks = knowledgeValidator.checkPromptLeakView(st, target, text.toString());
            if (!leaks.isEmpty()) {
                log.warn("拦截会向目标泄露未授权秘密的劝说提案（{} -> {}）：{}", actor.getId(), target.id(), String.join("；", leaks));
                continue;
            }
            out.add(p);
        }
        return out;
    }

    private List<Map<String, Object>> validatePrivateMessages(SaveState st, Actor actor, List<Map<String, Object>> raw) {
        List<Map<String, Object>> safe = privateMessageService.sanitizeMessages(st, actor, raw);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> m : safe) {
            String toId = str(m.get("targetId"));
            ActorView target = toId.isBlank() ? null : actorReader.find(toId).orElse(null);
            if (target == null) continue;
            List<String> leaks = knowledgeValidator.checkPromptLeakView(st, target, str(m.get("text")));
            if (!leaks.isEmpty()) {
                log.warn("拦截会向收件人泄露未授权秘密的私聊（{} -> {}）：{}", actor.getId(), target.id(), String.join("；", leaks));
                continue;
            }
            out.add(m);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> validateRelations(SaveState st, String observerId, List<Map<String, Object>> raw,
                                                        String howEvidence, String learningEvidence, String claimFreeEvidence) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (raw == null) return out;
        Set<String> authorized = knowledgeService.authorizedSecretIds(observerId, st);
        for (Map<String, Object> r : raw) {
            ActorView subject = actorReader.find(str(r.get("subjectRaw"))).orElse(null);
            if (subject == null) subject = actorReader.find(str(r.get("subject"))).orElse(null);
            if (subject == null) {
                log.warn("忽略无法解析对象的角色认知变化（{}）：{}", observerId, r.get("subjectRaw") != null ? r.get("subjectRaw") : r.get("subject"));
                continue;
            }
            if (subject.id().equals(observerId)) continue;
            String topic = str(r.get("topic"));
            if (topic.isBlank()) topic = "attitude";
            if (!CharacterAgentContract.TOPICS.contains(topic)) {
                log.warn("忽略非法认知 topic（{}）：{}", observerId, topic);
                continue;
            }
            String how = str(r.get("how"));
            String secretId = str(r.get("secretId"));
            if (topic.equals("learned_secret")) {
                if (secretId.isBlank()) { log.warn("忽略缺少 secretId 的 learned_secret"); continue; }
                // 如果该秘密只是被未授权指控（claim，未证实），不能仅凭该指控就把 learned_secret 记为已知；
                // 必须有事实/已验证来源/自身发言等非指控证据。
                String evForLearn = secretClaimService.hasUnverifiedClaim(st, secretId, st.getPlayerId())
                        ? nullToEmpty(claimFreeEvidence) : learningEvidence;
                List<String> errs = knowledgeValidator.checkSecretLearning(st, observerId, secretId, evForLearn);
                if (!errs.isEmpty()) { log.warn("拦截无依据的秘密学习（{}）：{}", observerId, String.join("；", errs)); continue; }
                if (how.isBlank()) {
                    Map<String, Object> sec = knowledgeService.findSecret(secretId);
                    how = "得知秘密：" + (sec == null ? secretId : String.valueOf(sec.getOrDefault("text", secretId)));
                }
            }
            if (how.isBlank() || how.length() > 240) {
                log.warn("忽略缺少/过长 how 的认知变化（{}）", observerId);
                continue;
            }
            if (!knowledgeValidator.evidenceSupports(how, howEvidence)) {
                log.warn("拦截缺少本回合证据支撑的认知变化（{}）：{}", observerId, how);
                continue;
            }
            String confidence = str(r.get("confidence"));
            if (!CharacterAgentContract.CONFIDENCES.contains(confidence)) confidence = "suspected";
            if (topic.equals("learned_secret")) confidence = "known";
            boolean keyEvent = Boolean.TRUE.equals(r.get("keyEvent"))
                    || topic.equals("reconcile") || topic.equals("conflict")
                    || (r.get("importance") instanceof Number n && n.doubleValue() >= 0.8);
            double importance = r.get("importance") instanceof Number n ? n.doubleValue() : (keyEvent ? 0.85 : 0.5);

            Map<String, Object> e = new LinkedHashMap<>();
            e.put("observer", observerId);
            e.put("subject", subject.id());
            e.put("topic", topic);
            if (!str(r.get("from")).isBlank()) e.put("from", str(r.get("from")));
            if (!str(r.get("to")).isBlank()) e.put("to", str(r.get("to")));
            if (!str(r.get("attitude")).isBlank()) e.put("attitude", str(r.get("attitude")));
            if (!str(r.get("knownAs")).isBlank()) {
                e.put("knownAs", str(r.get("knownAs")));
            } else if (knowledgeService.impressionFor(observerId, subject.id()) == null) {
                e.put("knownAs", knowledgeService.displayNameForView(observerId, subject));
            }
            if (r.get("knowsIdentity") instanceof Boolean b) {
                boolean knowsId = b;
                String trueName = String.valueOf(knowledgeService.secretInfoView(subject).getOrDefault("trueName", subject.name()));
                String publicName = String.valueOf(knowledgeService.publicInfoView(subject).getOrDefault("publicName", subject.name()));
                if (!trueName.equals(publicName) && !observerHasAnySecretOf(observerId, subject, authorized)) knowsId = false;
                e.put("knowsIdentity", knowsId);
            }
            if (topic.equals("learned_secret")) {
                e.put("secretId", secretId);
                e.put("knownSecretIds", List.of(secretId));
            } else if (r.get("knownSecretIds") instanceof List<?> ids) {
                List<String> valid = new ArrayList<>();
                for (Object id : ids) if (id != null && authorized.contains(String.valueOf(id))) valid.add(String.valueOf(id));
                if (!valid.isEmpty()) e.put("knownSecretIds", valid);
            }
            e.put("how", how);
            e.put("confidence", confidence);
            e.put("importance", importance);
            e.put("keyEvent", keyEvent);
            out.add(e);
        }
        return out;
    }

    private boolean observerHasAnySecretOf(String observerId, ActorView subject, Set<String> authorized) {
        for (Map<String, Object> s : knowledgeService.secretsOfView(subject)) {
            if (authorized.contains(String.valueOf(s.get("id")))) return true;
        }
        return false;
    }

    private static String str(Object o) { return o == null ? "" : String.valueOf(o).trim(); }
    private static String nullToEmpty(String s) { return s == null ? "" : s; }
}
