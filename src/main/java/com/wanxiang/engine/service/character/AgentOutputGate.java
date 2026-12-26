package com.wanxiang.engine.service.character;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.PrivateMessageService;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.knowledge.KnowledgeValidator;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.secret.SecretClaimService;
import com.wanxiang.engine.domain.secret.SecretMatcher;
import com.wanxiang.engine.domain.agent.AgentContribution;
import com.wanxiang.engine.domain.agent.AgentPrivateMessage;
import com.wanxiang.engine.domain.agent.AgentRelation;
import com.wanxiang.engine.domain.agent.GoalUpdate;
import com.wanxiang.engine.domain.agent.InfluenceProposal;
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
    private final CharacterGoalService characterGoalService;
    private final SecretClaimService secretClaimService;
    private final PrivateMessageService privateMessageService;

    private record PendingAgent(AgentContribution contribution, ActorView actor,
                                Set<String> exposedNow, List<AgentRelation> relations,
                                Set<String> learnedNow, List<InfluenceProposal> proposals,
                                List<GoalUpdate> goalUpdates,
                                List<AgentPrivateMessage> privateMessages) {}

    public List<AgentContribution> validate(SaveState st,
                                                                  List<AgentContribution> parsed,
                                                                  JsonNode baseFacts, String playerInput) {
        List<PendingAgent> pending = new ArrayList<>();
        if (parsed != null) {
            for (AgentContribution c : parsed) {
                ActorView actor = actorReader.find(c.actorId()).orElse(null);
                if (actor == null) continue;
                boolean hearsPlayer = KnowledgeService.perceivesPlayerActionFullyView(actor, st.getPlayerId(), baseFacts);
                String factsOnly = factsEvidenceFor(actor, baseFacts);
                String observerBase = (factsOnly + (hearsPlayer ? " " + nullToEmpty(playerInput) : "")).trim();
                String ownText = nullToEmpty(c.speech()) + " " + nullToEmpty(c.action());
                String claimFreeBase = (factsOnly + " " + ownText).trim();
                Set<String> exposedNow = exposedSecretIds(st, actor, observerBase);
                List<AgentRelation> rels = validateRelations(st, c.actorId(), c.relations(),
                        (observerBase + " " + ownText).trim(), observerBase, claimFreeBase);
                Set<String> learnedNow = learnedSecretIds(rels);
                List<InfluenceProposal> proposals = validateProposals(st, actor, c.influenceProposals());
                List<GoalUpdate> goalUpdates = characterGoalService.sanitizeGoalUpdatesView(st, actor, c.goalUpdates());
                List<AgentPrivateMessage> privateMessages = validatePrivateMessages(st, actor, c.privateMessages());
                pending.add(new PendingAgent(c, actor, exposedNow, rels, learnedNow, proposals, goalUpdates, privateMessages));
            }
        }

        List<AgentContribution> accepted = new ArrayList<>();
        Set<String> temporaryCitable = new LinkedHashSet<>();
        while (!pending.isEmpty()) {
            boolean progressed = false;
            Iterator<PendingAgent> it = pending.iterator();
            while (it.hasNext()) {
                PendingAgent p = it.next();
                Set<String> authorizedNow = new LinkedHashSet<>(p.exposedNow());
                authorizedNow.addAll(p.learnedNow());
                authorizedNow.addAll(temporaryCitable);
                List<String> leaks = knowledgeValidator.checkAgentOutputView(st, p.actor(), checkText(p.contribution()), authorizedNow);
                if (!leaks.isEmpty()) continue;
                it.remove();
                progressed = true;
                AgentContribution c = p.contribution();
                accepted.add(new AgentContribution(c.actorId(), c.actorName(), c.speech(), c.action(),
                        c.intent(), c.emotion(), c.memoryNote(), p.relations(), c.agendaAdvance(),
                        new ArrayList<>(authorizedNow), p.proposals(), p.goalUpdates(), p.privateMessages(),
                        c.combatInitiations()));
                Set<String> publicSecrets = SecretMatcher.matchedSecretIds(
                        nullToEmpty(c.speech()) + " " + nullToEmpty(c.action()), knowledgeService.allSecretDescriptors());
                if (!publicSecrets.isEmpty()) temporaryCitable.addAll(publicSecrets);
            }
            if (!progressed) {
                for (PendingAgent p : pending) {
                    Set<String> authorizedNow = new LinkedHashSet<>(p.exposedNow());
                    authorizedNow.addAll(p.learnedNow());
                    authorizedNow.addAll(temporaryCitable);
                    List<String> leaks = knowledgeValidator.checkAgentOutputView(st, p.actor(), checkText(p.contribution()), authorizedNow);
                    log.warn("角色 Agent 输出被硬拦截（{}）：{}", p.contribution().actorId(), String.join("；", leaks));
                }
                break;
            }
        }
        return accepted;
    }

    /** 从该角色本回合听到/看到的证据中识别已暴露给其的秘密（排除已知/自有） */
    private Set<String> exposedSecretIds(SaveState st, ActorView observer, String observerEvidence) {
        Set<String> out = new LinkedHashSet<>();
        if (observer == null || observerEvidence == null || observerEvidence.isBlank()) return out;
        Set<String> already = knowledgeService.authorizedSecretIds(observer.id(), st);
        Set<String> matched = SecretMatcher.matchedSecretIds(observerEvidence, knowledgeService.allSecretDescriptors());
        for (String sid : matched) {
            if (already.contains(sid)) continue;
            Map<String, Object> sec = knowledgeService.findSecret(sid);
            if (sec != null && observer.id().equals(String.valueOf(sec.get("ownerId")))) continue;
            out.add(sid);
        }
        return out;
    }

    /** 某个角色能用于认知校验的证据文本：只取 perceived_by 包含自己的 fact（partial 只取可观察部分） */
    private String factsEvidenceFor(ActorView observer, JsonNode facts) {
        StringBuilder sb = new StringBuilder();
        if (facts != null && facts.isArray()) {
            for (JsonNode f : facts) {
                if (!KnowledgeService.perceivesFactView(observer, f)) continue;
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

    private Set<String> learnedSecretIds(List<AgentRelation> relations) {
        Set<String> out = new LinkedHashSet<>();
        if (relations == null) return out;
        for (AgentRelation r : relations) {
            if (r != null && "learned_secret".equals(str(r.topic())) && r.secretId() != null && !r.secretId().isBlank()) {
                out.add(r.secretId());
            }
        }
        return out;
    }

    private String checkText(AgentContribution c) {
        StringBuilder sb = new StringBuilder(String.join("\n", nullToEmpty(c.speech()), nullToEmpty(c.action()),
                nullToEmpty(c.intent()), nullToEmpty(c.memoryNote())));
        if (c.influenceProposals() != null) {
            for (InfluenceProposal p : c.influenceProposals()) {
                if (p == null) continue;
                sb.append("\n").append(nullToEmpty(p.topic()))
                        .append(" ").append(nullToEmpty(p.argument()))
                        .append(" ").append(nullToEmpty(p.offer()))
                        .append(" ").append(nullToEmpty(p.suggestedGoal()));
                if (p.suggestedSteps() != null) {
                    for (String s : p.suggestedSteps()) sb.append(" ").append(s == null ? "" : s);
                }
            }
        }
        if (c.goalUpdates() != null) {
            for (GoalUpdate u : c.goalUpdates()) {
                if (u == null) continue;
                sb.append("\n").append(nullToEmpty(u.newGoal()))
                        .append(" ").append(nullToEmpty(u.condition()))
                        .append(" ").append(nullToEmpty(u.reason()));
                if (u.steps() != null) {
                    for (String s : u.steps()) sb.append(" ").append(s == null ? "" : s);
                }
            }
        }
        if (c.privateMessages() != null) {
            for (AgentPrivateMessage pm : c.privateMessages()) {
                if (pm == null) continue;
                sb.append("\n").append(nullToEmpty(pm.text()));
            }
        }
        if (c.combatInitiations() != null) {
            for (com.wanxiang.engine.domain.agent.CombatInitiation ci : c.combatInitiations()) {
                if (ci == null) continue;
                sb.append("\n").append(nullToEmpty(ci.reason()));
                if (ci.targets() != null) for (String t : ci.targets()) sb.append(" ").append(nullToEmpty(t));
            }
        }
        return sb.toString();
    }

    private List<InfluenceProposal> validateProposals(SaveState st, ActorView actor,
                                                                            List<InfluenceProposal> raw) {
        List<InfluenceProposal> safe = characterGoalService.sanitizeProposalsView(st, actor, raw);
        List<InfluenceProposal> out = new ArrayList<>();
        for (InfluenceProposal p : safe) {
            if (p == null) continue;
            String toId = str(p.targetId());
            ActorView target = toId.isBlank() ? null : actorReader.find(toId).orElse(null);
            if (target == null) continue;
            StringBuilder text = new StringBuilder();
            text.append(' ').append(nullToEmpty(p.topic()))
                    .append(' ').append(nullToEmpty(p.argument()))
                    .append(' ').append(nullToEmpty(p.offer()))
                    .append(' ').append(nullToEmpty(p.suggestedGoal()))
                    .append(' ').append(nullToEmpty(p.evidence()));
            if (p.suggestedSteps() != null) {
                for (String s : p.suggestedSteps()) text.append(' ').append(s);
            }
            List<String> leaks = knowledgeValidator.checkPromptLeakView(st, target, text.toString());
            if (!leaks.isEmpty()) {
                log.warn("拦截会向目标泄露未授权秘密的劝说提案（{} -> {}）：{}", actor.id(), target.id(), String.join("；", leaks));
                continue;
            }
            out.add(p);
        }
        return out;
    }

    private List<AgentPrivateMessage> validatePrivateMessages(
            SaveState st, ActorView actor, List<AgentPrivateMessage> raw) {
        List<AgentPrivateMessage> safe = privateMessageService.sanitizeMessagesView(st, actor, raw);
        List<AgentPrivateMessage> out = new ArrayList<>();
        for (AgentPrivateMessage m : safe) {
            if (m == null) continue;
            String toId = str(m.targetId());
            ActorView target = toId.isBlank() ? null : actorReader.find(toId).orElse(null);
            if (target == null) continue;
            List<String> leaks = knowledgeValidator.checkPromptLeakView(st, target, nullToEmpty(m.text()));
            if (!leaks.isEmpty()) {
                log.warn("拦截会向收件人泄露未授权秘密的私聊（{} -> {}）：{}", actor.id(), target.id(), String.join("；", leaks));
                continue;
            }
            out.add(m);
        }
        return out;
    }

    private List<AgentRelation> validateRelations(SaveState st, String observerId,
                                                                        List<AgentRelation> raw,
                                                                        String howEvidence, String learningEvidence,
                                                                        String claimFreeEvidence) {
        List<AgentRelation> out = new ArrayList<>();
        if (raw == null) return out;
        Set<String> authorized = knowledgeService.authorizedSecretIds(observerId, st);
        for (AgentRelation r : raw) {
            if (r == null) continue;
            ActorView subject = actorReader.find(str(r.subjectRaw())).orElse(null);
            if (subject == null) subject = actorReader.find(str(r.subject())).orElse(null);
            if (subject == null) {
                log.warn("忽略无法解析对象的角色认知变化（{}）：{}", observerId,
                        r.subjectRaw() != null ? r.subjectRaw() : r.subject());
                continue;
            }
            if (subject.id().equals(observerId)) continue;
            String topic = str(r.topic());
            if (topic.isBlank()) topic = "attitude";
            if (!CharacterAgentContract.TOPICS.contains(topic)) {
                log.warn("忽略非法认知 topic（{}）：{}", observerId, topic);
                continue;
            }
            String how = str(r.how());
            String secretId = str(r.secretId());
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
            String confidence = str(r.confidence());
            if (!CharacterAgentContract.CONFIDENCES.contains(confidence)) confidence = "suspected";
            if (topic.equals("learned_secret")) confidence = "known";
            boolean keyEvent = Boolean.TRUE.equals(r.keyEvent())
                    || topic.equals("reconcile") || topic.equals("conflict")
                    || (r.importance() != null && r.importance() >= 0.8);
            double importance = r.importance() != null ? r.importance() : (keyEvent ? 0.85 : 0.5);
            String knownAs = str(r.knownAs());
            if (knownAs.isBlank() && knowledgeService.impressionFor(observerId, subject.id()) == null) {
                knownAs = knowledgeService.displayNameForView(observerId, subject);
            }
            Boolean knowsIdentity = null;
            if (r.knowsIdentity() != null) {
                boolean knowsId = r.knowsIdentity();
                String trueName = String.valueOf(knowledgeService.secretInfoView(subject).getOrDefault("trueName", subject.name()));
                String publicName = String.valueOf(knowledgeService.publicInfoView(subject).getOrDefault("publicName", subject.name()));
                if (!trueName.equals(publicName) && !observerHasAnySecretOf(observerId, subject, authorized)) knowsId = false;
                knowsIdentity = knowsId;
            }
            List<String> knownSecretIds = null;
            if (topic.equals("learned_secret")) {
                knownSecretIds = List.of(secretId);
            } else if (r.knownSecretIds() != null) {
                List<String> valid = new ArrayList<>();
                for (String id : r.knownSecretIds()) if (id != null && authorized.contains(id)) valid.add(id);
                if (!valid.isEmpty()) knownSecretIds = valid;
            }
            out.add(new AgentRelation(
                    observerId,
                    null,
                    subject.id(),
                    topic,
                    r.from(),
                    r.to(),
                    r.attitude(),
                    knownAs,
                    knowsIdentity,
                    topic.equals("learned_secret") ? secretId : null,
                    knownSecretIds,
                    how,
                    confidence,
                    importance,
                    keyEvent));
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
