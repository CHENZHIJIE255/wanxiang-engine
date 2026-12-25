package com.wanxiang.engine.service.character;

import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.StateData;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.knowledge.KnowledgeValidator;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.secret.SecretKnowledgeService;
import com.wanxiang.engine.service.secret.SecretRuntimeFileWriter;
import com.wanxiang.engine.domain.agent.AgentContribution;
import com.wanxiang.engine.domain.agent.AgentRelation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 角色 Agent 结果落库器：在 applyTurn 短事务内追加 relations、重算 impressions，
 * learned_secret 写入知识日志（SecretKnowledgeService），并刷新该角色的派生知识文件。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CharacterRelationApplier {

    private final KnowledgeService knowledgeService;
    private final KnowledgeValidator knowledgeValidator;
    private final SecretKnowledgeService secretKnowledgeService;
    private final SecretRuntimeFileWriter fileWriter;
    private final ActorReader actorReader;

    public int applyRelations(SaveState st, List<AgentContribution> contributions,
                              List<String> eventIds, String evidence, int turn) {
        if (contributions == null || contributions.isEmpty()) return 0;
        String sourceEventId = eventIds != null && !eventIds.isEmpty() ? eventIds.get(0) : null;
        int applied = 0;
        for (AgentContribution c : contributions) {
            boolean observerExists = actorReader.existsById(c.actorId());
            if (observerExists && !c.relations().isEmpty()) {
                for (AgentRelation r : c.relations()) {
                    if (r == null) continue;
                    String subjectId = str(r.subject());
                    if (subjectId.isBlank() || !actorReader.existsById(subjectId)) continue;
                    String topic = str(r.topic());
                    String how = str(r.how());
                    if (!CharacterAgentContract.TOPICS.contains(topic) || how.isBlank()) continue;
                    if (!knowledgeValidator.evidenceSupports(how, evidence)) {
                        log.warn("apply 时忽略无证据认知变化（{}）：{}", c.actorId(), how);
                        continue;
                    }
                    String secretId = str(r.secretId());
                    if (topic.equals("learned_secret")) {
                        List<String> errs = knowledgeValidator.checkSecretLearning(st, c.actorId(), secretId, evidence);
                        if (!errs.isEmpty()) {
                            log.warn("apply 时拦截秘密学习（{}）：{}", c.actorId(), String.join("；", errs));
                            continue;
                        }
                        secretKnowledgeService.recordLearnedSecret(st, c.actorId(), secretId, subjectId, how, sourceEventId, turn);
                    }
                    Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("source", "runtime");
                    entry.put("sourceEventId", sourceEventId);
                    entry.put("observer", c.actorId());
                    entry.put("subject", subjectId);
                    entry.put("topic", topic);
                    if (r.from() != null) entry.put("from", r.from());
                    if (r.to() != null) entry.put("to", r.to());
                    if (r.attitude() != null) entry.put("attitude", r.attitude());
                    if (r.knownAs() != null) entry.put("knownAs", r.knownAs());
                    if (r.knowsIdentity() != null) entry.put("knowsIdentity", r.knowsIdentity());
                    if (r.knownSecretIds() != null) entry.put("knownSecretIds", r.knownSecretIds());
                    if (r.secretId() != null) entry.put("secretId", r.secretId());
                    entry.put("how", how);
                    entry.put("confidence", r.confidence() != null ? r.confidence() : "suspected");
                    entry.put("importance", r.importance() != null ? r.importance() : 0.5);
                    entry.put("keyEvent", Boolean.TRUE.equals(r.keyEvent()));
                    boolean duplicate = knowledgeService.relationsOf(c.actorId()).stream().anyMatch(x ->
                            subjectId.equals(String.valueOf(x.get("subject")))
                                    && topic.equals(String.valueOf(x.get("topic")))
                                    && how.equals(String.valueOf(x.get("how")))
                                    && (sourceEventId != null
                                        ? sourceEventId.equals(String.valueOf(x.get("sourceEventId")))
                                        : StateData.num(x.get("turn"), -1) == turn));
                    if (duplicate) continue;
                    knowledgeService.appendRelationByActorId(c.actorId(), entry, turn);
                    applied++;
                }
            }
            // 同步该角色自己的派生知识日志（data/secrets/characters/<actorId>.json）
            fileWriter.writeCharacterKnowledgeFile(st, c.actorId());
        }
        return applied;
    }

    private static String str(Object o) { return o == null ? "" : String.valueOf(o).trim(); }
}
