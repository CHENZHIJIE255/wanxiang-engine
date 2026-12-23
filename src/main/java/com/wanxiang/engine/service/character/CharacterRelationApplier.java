package com.wanxiang.engine.service.character;

import com.wanxiang.engine.entity.Actor;
import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.repo.ActorRepo;
import com.wanxiang.engine.service.StateData;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.knowledge.KnowledgeValidator;
import com.wanxiang.engine.service.secret.SecretKnowledgeService;
import com.wanxiang.engine.service.secret.SecretRuntimeFileWriter;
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
    private final ActorRepo actorRepo;

    public int applyRelations(SaveState st, List<CharacterAgentService.AgentContribution> contributions,
                              List<String> eventIds, String evidence, int turn) {
        if (contributions == null || contributions.isEmpty()) return 0;
        String sourceEventId = eventIds != null && !eventIds.isEmpty() ? eventIds.get(0) : null;
        int applied = 0;
        for (CharacterAgentService.AgentContribution c : contributions) {
            Actor observer = actorRepo.findById(c.actorId()).orElse(null);
            if (observer != null && !c.relations().isEmpty()) {
                for (Map<String, Object> r : c.relations()) {
                    Actor subject = actorRepo.findById(str(r.get("subject"))).orElse(null);
                    if (subject == null) continue;
                    String topic = str(r.get("topic"));
                    String how = str(r.get("how"));
                    if (!CharacterAgentContract.TOPICS.contains(topic) || how.isBlank()) continue;
                    if (!knowledgeValidator.evidenceSupports(how, evidence)) {
                        log.warn("apply 时忽略无证据认知变化（{}）：{}", c.actorId(), how);
                        continue;
                    }
                    String secretId = str(r.get("secretId"));
                    if (topic.equals("learned_secret")) {
                        List<String> errs = knowledgeValidator.checkSecretLearning(st, c.actorId(), secretId, evidence);
                        if (!errs.isEmpty()) {
                            log.warn("apply 时拦截秘密学习（{}）：{}", c.actorId(), String.join("；", errs));
                            continue;
                        }
                        secretKnowledgeService.recordLearnedSecret(st, c.actorId(), secretId, subject.getId(), how, sourceEventId, turn);
                    }
                    Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("source", "runtime");
                    entry.put("sourceEventId", sourceEventId);
                    entry.put("observer", c.actorId());
                    entry.put("subject", subject.getId());
                    entry.put("topic", topic);
                    for (String k : List.of("from", "to", "attitude", "knownAs", "knowsIdentity", "knownSecretIds", "secretId")) {
                        if (r.get(k) != null) entry.put(k, r.get(k));
                    }
                    entry.put("how", how);
                    entry.put("confidence", r.getOrDefault("confidence", "suspected"));
                    entry.put("importance", r.getOrDefault("importance", 0.5));
                    entry.put("keyEvent", Boolean.TRUE.equals(r.get("keyEvent")));
                    boolean duplicate = knowledgeService.relationsOf(c.actorId()).stream().anyMatch(x ->
                            subject.getId().equals(String.valueOf(x.get("subject")))
                                    && topic.equals(String.valueOf(x.get("topic")))
                                    && how.equals(String.valueOf(x.get("how")))
                                    && (sourceEventId != null
                                        ? sourceEventId.equals(String.valueOf(x.get("sourceEventId")))
                                        : StateData.num(x.get("turn"), -1) == turn));
                    if (duplicate) continue;
                    knowledgeService.appendRelation(observer, entry, turn);
                    applied++;
                }
            }
            // 本回合现场听到/看到的秘密授权最后落库
            if (c.grantedSecrets() != null) {
                for (String sid : c.grantedSecrets()) knowledgeService.addLearnedSecret(st, c.actorId(), sid);
            }
            // 同步该角色自己的派生知识日志（data/secrets/characters/<actorId>.json）
            fileWriter.writeCharacterKnowledgeFile(st, c.actorId());
        }
        return applied;
    }

    private static String str(Object o) { return o == null ? "" : String.valueOf(o).trim(); }
}
