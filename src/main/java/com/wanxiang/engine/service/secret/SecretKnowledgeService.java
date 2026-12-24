package com.wanxiang.engine.service.secret;

import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.StateData;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.character.CharacterAgentService;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 角色级秘密知识领域服务：
 * - 把 exposure 的 heardBy 落到 secretKnowledgeLog（主数据源）并同步学习关系/印象；
 * - 提供秘密来源（provenance）与角色派生知识视图；
 * - 迁移旧存档的 secretKnowledge / 旧 relations / 旧 exposures 到知识日志。
 * 底层存储统一走 SecretStateStore，授权统一走 SecretAuthorizationPolicy。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SecretKnowledgeService {

    private final SecretStateStore stateStore;
    private final KnowledgeService knowledgeService;
    private final ActorReader actorReader;

    /**
     * 把本回合暴露台账的 heardBy 逐个落到角色自己的知识账本：
     * - secretKnowledgeLog[actorId]（append-only 主数据源）
     * - secretKnowledge 兼容缓存（由 appendKnowledgeEntry 自动同步）
     * - relations / impressions 自动追加一条幂等 learned_secret 关系
     */
    public int recordExposureKnowledge(SaveState st, List<Map<String, Object>> exposures) {
        if (st == null || st.getData() == null || exposures == null || exposures.isEmpty()) return 0;
        int nextTurn = SaveStateData.of(st).turnNo() + 1;
        int recorded = 0;
        for (Map<String, Object> e : exposures) {
            if (e == null) continue;
            String sid = str(e.get("secretId"));
            if (sid.isBlank()) continue;
            Map<String, Object> secret = knowledgeService.findSecret(sid);
            if (secret == null) continue;
            String ownerId = str(secret.get("ownerId"));
            String revealedBy = str(e.get("revealedBy"));
            String matched = str(e.get("matched"));
            List<String> sources = SecretStateStore.stringList(e.get("sources"));
            for (String actorId : SecretStateStore.stringList(e.get("heardBy"))) {
                if (actorId.isBlank() || actorId.equals(ownerId)) continue;
                ActorView actor = actorReader.find(actorId).orElse(null);
                if (actor == null) continue;
                if (staticallyKnows(actorId, secret)) continue;
                if (stateStore.hasKnowledgeLog(st, actorId, sid)) continue;
                String revealerName = actorDisplayName(actorId, revealedBy);
                String how = PromptLabels.get("secret_knowledge.001") + revealerName + PromptLabels.get("secret_knowledge.002") + (matched.isBlank() ? "" : PromptLabels.get("secret_knowledge.003") + matched + PromptLabels.get("secret_knowledge.004"));
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("turn", StateData.num(e.get("turn"), nextTurn));
                entry.put("day", StateData.num(e.get("day"), st.getDay()));
                entry.put("hour", StateData.num(e.get("hour"), st.getHour()));
                entry.put("minute", StateData.num(e.get("minute"), st.getMinute()));
                entry.put("secretId", sid);
                entry.put("ownerId", ownerId);
                entry.put("source", "exposure");
                entry.put("sources", new ArrayList<>(sources));
                entry.put("revealedBy", revealedBy.isBlank() ? null : revealedBy);
                entry.put("matched", matched.isBlank() ? null : matched);
                entry.put("how", limitText(how, 240));
                entry.put("confidence", "known");
                stateStore.appendKnowledgeEntry(st, actorId, entry);
                ensureLearnedSecretRelation(actor.id(), ownerId, sid, entry);
                recorded++;
            }
        }
        return recorded;
    }

    /** 显式 learned_secret 关系通过校验后调用：补充角色级知识日志（relation 本身由 applier 追加） */
    public void recordLearnedSecret(SaveState st, String actorId, String secretId, String revealedBy,
                                    String how, String eventId, int turn) {
        if (st == null || st.getData() == null || actorId == null || secretId == null || actorId.isBlank() || secretId.isBlank()) return;
        Map<String, Object> secret = knowledgeService.findSecret(secretId);
        if (secret == null) return;
        String ownerId = str(secret.get("ownerId"));
        if (actorId.equals(ownerId)) return;
        if (!stateStore.hasKnowledgeLog(st, actorId, secretId)) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("turn", turn);
            entry.put("day", st.getDay());
            entry.put("hour", st.getHour());
            entry.put("minute", st.getMinute());
            entry.put("secretId", secretId);
            entry.put("ownerId", ownerId);
            entry.put("source", "learned_secret");
            entry.put("sources", new ArrayList<>(List.of("learned_secret")));
            entry.put("revealedBy", revealedBy == null || revealedBy.isBlank() ? null : revealedBy);
            entry.put("how", limitText(how == null || how.isBlank() ? PromptLabels.get("secret_knowledge.005") : how, 240));
            entry.put("eventId", eventId == null || eventId.isBlank() ? null : eventId);
            entry.put("confidence", "known");
            stateStore.appendKnowledgeEntry(st, actorId, entry);
        } else {
            stateStore.addKnowledgeCache(st, actorId, secretId);
        }
    }

    /** 某个角色对某条秘密的授权来源；用于角色视图/派生日志（own / knownBy / exposure / learned_secret / runtime） */
    public Map<String, Object> secretProvenance(String observerId, String secretId, SaveState st) {
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Object> secret = knowledgeService.findSecret(secretId);
        String ownerId = secret == null ? "" : str(secret.get("ownerId"));
        if (observerId != null && observerId.equals(ownerId)) {
            out.put("source", "own");
            out.put("learnedTurn", 0);
            out.put("how", PromptLabels.get("secret_knowledge.006"));
            return out;
        }
        if (secret != null && secret.get("knownBy") instanceof List<?> kb) {
            for (Object o : kb) if (observerId != null && observerId.equals(String.valueOf(o))) {
                out.put("source", "knownBy");
                out.put("learnedTurn", 0);
                out.put("how", PromptLabels.get("secret_knowledge.007"));
                return out;
            }
        }
        if (observerId != null) {
            for (Map<String, Object> m : stateStore.knowledgeLog(st, observerId)) {
                if (!secretId.equals(String.valueOf(m.get("secretId")))) continue;
                out.put("source", m.get("source") != null ? String.valueOf(m.get("source")) : "exposure");
                if (m.get("turn") != null) out.put("learnedTurn", StateData.num(m.get("turn"), 0));
                copyIfPresent(out, m, "revealedBy");
                copyIfPresent(out, m, "how");
                copyIfPresent(out, m, "eventId");
                copyIfPresent(out, m, "matched");
                copyIfPresent(out, m, "sources");
                addRevealerName(out, observerId, str(out.get("revealedBy")));
                return out;
            }
            // 兼容旧存档：relations 里显式 learned_secret
            for (Map<String, Object> r : knowledgeService.relationsOf(observerId)) {
                if (!"learned_secret".equals(str(r.get("topic"))) || !secretId.equals(str(r.get("secretId")))) continue;
                out.put("source", "learned_secret");
                if (r.get("turn") != null) out.put("learnedTurn", StateData.num(r.get("turn"), 0));
                copyIfPresent(out, r, "how");
                copyIfPresent(out, r, "sourceEventId");
                if (out.containsKey("sourceEventId")) out.put("eventId", out.remove("sourceEventId"));
                copyIfPresent(out, r, "subject");
                if (out.containsKey("subject")) out.put("revealedBy", out.remove("subject"));
                addRevealerName(out, observerId, str(out.get("revealedBy")));
                return out;
            }
            if (stateStore.knowledgeCacheSecretIds(st, observerId).contains(secretId)) {
                out.put("source", "runtime");
                out.put("how", PromptLabels.get("secret_knowledge.008"));
                return out;
            }
            // 同回合内存快照：暴露台账尚未落库，但视图/校验已经能拿到授权
            for (Map<String, Object> e : stateStore.exposures(st)) {
                if (!secretId.equals(String.valueOf(e.get("secretId")))) continue;
                Object heard = e.get("heardBy");
                if (!(heard instanceof List<?> hl) || hl.stream().noneMatch(x -> observerId.equals(String.valueOf(x)))) continue;
                out.put("source", "exposure");
                if (e.get("turn") != null) out.put("learnedTurn", StateData.num(e.get("turn"), 0));
                copyIfPresent(out, e, "revealedBy");
                copyIfPresent(out, e, "matched");
                copyIfPresent(out, e, "sources");
                String rb = str(out.get("revealedBy"));
                String revealerName = actorDisplayName(observerId, rb);
                String how = PromptLabels.get("secret_knowledge.001") + revealerName + PromptLabels.get("secret_knowledge.002") + (str(out.get("matched")).isBlank() ? "" : PromptLabels.get("secret_knowledge.003") + str(out.get("matched")) + PromptLabels.get("secret_knowledge.004"));
                out.put("how", how);
                addRevealerName(out, observerId, rb);
                return out;
            }
        }
        out.put("source", "authorized");
        return out;
    }

    /** 角色级派生知识视图（用于写入 data/secrets/characters/<actorId>.json） */
    public Map<String, Object> characterKnowledgeView(String actorId, SaveState st) {
        ActorView actor = actorId == null ? null : actorReader.find(actorId).orElse(null);
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("_generated", true);
        doc.put("actorId", actorId);
        doc.put("actorName", actor == null ? actorId : actor.name());
        doc.put("turn", st == null ? 0 : SaveStateData.of(st).turnNo() + 1);
        List<Map<String, Object>> known = new ArrayList<>();
        if (st != null && actorId != null) {
            for (String sid : knowledgeService.authorizedSecretIds(actorId, st)) {
                Map<String, Object> secret = knowledgeService.findSecret(sid);
                if (secret == null) continue;
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("secretId", sid);
                String ownerId = str(secret.get("ownerId"));
                ActorView owner = ownerId.isBlank() ? null : actorReader.find(ownerId).orElse(null);
                item.put("ownerId", ownerId);
                item.put("ownerKnownAs", owner == null ? ownerId : knowledgeService.displayNameForView(actorId, owner));
                item.put("text", secret.get("text") == null ? "" : String.valueOf(secret.get("text")));
                Map<String, Object> prov = secretProvenance(actorId, sid, st);
                for (Map.Entry<String, Object> en : prov.entrySet()) item.put(en.getKey(), en.getValue());
                known.add(item);
            }
        }
        doc.put("knownSecrets", known);
        return doc;
    }

    /**
     * 旧存档迁移（幂等）：把旧 secretKnowledge 缓存、旧 relations 的 learned_secret、旧 exposures.heardBy
     * 补写进 secretKnowledgeLog；调用后知识日志成为完整主数据源。
     */
    public int migrateLegacyState(SaveState st) {
        if (st == null || st.getData() == null) return 0;
        if (stateStore.isLegacyMigrated(st)) return 0;
        int migrated = 0;
        int turn = SaveStateData.of(st).turnNo() + 1;
        for (ActorView a : actorReader.allIndividuals()) {
            if (a.kind() != ActorKind.INDIVIDUAL) continue;
            for (String sid : stateStore.knowledgeCacheSecretIds(st, a.id())) {
                Map<String, Object> secret = knowledgeService.findSecret(sid);
                if (secret == null || a.id().equals(str(secret.get("ownerId")))) continue;
                if (stateStore.hasKnowledgeLog(st, a.id(), sid)) continue;
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("turn", turn);
                entry.put("day", st.getDay());
                entry.put("hour", st.getHour());
                entry.put("minute", st.getMinute());
                entry.put("secretId", sid);
                entry.put("ownerId", str(secret.get("ownerId")));
                entry.put("source", "legacy");
                entry.put("sources", new ArrayList<>(List.of("legacy")));
                entry.put("how", PromptLabels.get("secret_knowledge.009"));
                entry.put("confidence", "known");
                stateStore.appendKnowledgeEntry(st, a.id(), entry);
                migrated++;
            }
            for (Map<String, Object> r : knowledgeService.relationsOf(a.id())) {
                if (!"learned_secret".equals(str(r.get("topic")))) continue;
                String sid = str(r.get("secretId"));
                if (sid.isBlank() || stateStore.hasKnowledgeLog(st, a.id(), sid)) continue;
                Map<String, Object> secret = knowledgeService.findSecret(sid);
                if (secret == null || a.id().equals(str(secret.get("ownerId")))) continue;
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("turn", StateData.num(r.get("turn"), turn));
                entry.put("day", st.getDay());
                entry.put("hour", st.getHour());
                entry.put("minute", st.getMinute());
                entry.put("secretId", sid);
                entry.put("ownerId", str(secret.get("ownerId")));
                entry.put("source", "learned_secret");
                entry.put("sources", new ArrayList<>(List.of("learned_secret")));
                copyIfPresent(entry, r, "how");
                copyIfPresent(entry, r, "sourceEventId");
                if (entry.containsKey("sourceEventId")) entry.put("eventId", entry.remove("sourceEventId"));
                copyIfPresent(entry, r, "subject");
                if (entry.containsKey("subject")) entry.put("revealedBy", entry.remove("subject"));
                entry.put("confidence", "known");
                stateStore.appendKnowledgeEntry(st, a.id(), entry);
                migrated++;
            }
        }
        for (Map<String, Object> e : stateStore.exposures(st)) {
            String sid = str(e.get("secretId"));
            if (sid.isBlank()) continue;
            Map<String, Object> secret = knowledgeService.findSecret(sid);
            if (secret == null) continue;
            String ownerId = str(secret.get("ownerId"));
            String revealedBy = str(e.get("revealedBy"));
            String matched = str(e.get("matched"));
            for (String actorId : SecretStateStore.stringList(e.get("heardBy"))) {
                if (actorId.isBlank() || actorId.equals(ownerId)) continue;
                if (!actorReader.existsById(actorId)) continue;
                if (stateStore.hasKnowledgeLog(st, actorId, sid)) continue;
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("turn", StateData.num(e.get("turn"), turn));
                entry.put("day", StateData.num(e.get("day"), st.getDay()));
                entry.put("hour", StateData.num(e.get("hour"), st.getHour()));
                entry.put("minute", StateData.num(e.get("minute"), st.getMinute()));
                entry.put("secretId", sid);
                entry.put("ownerId", ownerId);
                entry.put("source", "exposure");
                entry.put("sources", new ArrayList<>(SecretStateStore.stringList(e.get("sources"))));
                entry.put("revealedBy", revealedBy.isBlank() ? null : revealedBy);
                entry.put("matched", matched.isBlank() ? null : matched);
                String revealerName = actorDisplayName(actorId, revealedBy);
                entry.put("how", limitText(PromptLabels.get("secret_knowledge.001") + revealerName + PromptLabels.get("secret_knowledge.002") + (matched.isBlank() ? "" : PromptLabels.get("secret_knowledge.003") + matched + PromptLabels.get("secret_knowledge.004")), 240));
                entry.put("confidence", "known");
                stateStore.appendKnowledgeEntry(st, actorId, entry);
                migrated++;
            }
        }
        stateStore.markLegacyMigrated(st);
        if (migrated > 0) log.info(PromptLabels.get("secret_knowledge.010"), migrated);
        return migrated;
    }

    /**
     * 补写 grantedSecrets 到知识日志：正常情况下 exposure / learned_secret 已写日志会跳过；
     * 仅当 Agent 临场授权未覆盖到正式暴露记录时兜底，仍保持 secretKnowledgeLog 为完整主数据源。
     * 返回被补写的角色 id 列表（用于刷新角色派生知识文件）。
     */
    public List<String> recordGrantedSecrets(SaveState st, List<CharacterAgentService.AgentContribution> contributions, int turn) {
        List<String> affected = new ArrayList<>();
        if (st == null || st.getData() == null || contributions == null || contributions.isEmpty()) return affected;
        for (CharacterAgentService.AgentContribution c : contributions) {
            if (c.grantedSecrets() == null || c.grantedSecrets().isEmpty()) continue;
            ActorView actor = actorReader.find(c.actorId()).orElse(null);
            if (actor == null) continue;
            for (String sid : c.grantedSecrets()) {
                if (sid == null || sid.isBlank()) continue;
                Map<String, Object> secret = knowledgeService.findSecret(sid);
                if (secret == null) continue;
                String ownerId = str(secret.get("ownerId"));
                if (c.actorId().equals(ownerId) || staticallyKnows(c.actorId(), secret)) continue;
                if (stateStore.hasKnowledgeLog(st, c.actorId(), sid)) continue;
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("turn", turn);
                entry.put("day", st.getDay());
                entry.put("hour", st.getHour());
                entry.put("minute", st.getMinute());
                entry.put("secretId", sid);
                entry.put("ownerId", ownerId);
                entry.put("source", "granted");
                entry.put("sources", new ArrayList<>(List.of("granted")));
                entry.put("how", PromptLabels.get("secret_knowledge.011"));
                entry.put("confidence", "known");
                stateStore.appendKnowledgeEntry(st, c.actorId(), entry);
                ensureLearnedSecretRelation(actor.id(), ownerId, sid, entry);
                if (!affected.contains(c.actorId())) affected.add(c.actorId());
            }
        }
        return affected;
    }

    // ================= 工具 =================

    private boolean staticallyKnows(String actorId, Map<String, Object> secret) {
        if (secret == null || actorId == null) return false;
        if (actorId.equals(str(secret.get("ownerId")))) return true;
        if (secret.get("knownBy") instanceof List<?> kb) {
            for (Object o : kb) if (actorId.equals(String.valueOf(o))) return true;
        }
        return false;
    }

    private void ensureLearnedSecretRelation(String observerId, String ownerId, String secretId, Map<String, Object> knowledgeEntry) {
        if (observerId == null || observerId.isBlank() || ownerId == null || ownerId.isBlank()) return;
        if (knowledgeService.relationsOf(observerId).stream().anyMatch(r ->
                "learned_secret".equals(str(r.get("topic"))) && secretId.equals(str(r.get("secretId"))))) return;
        ActorView owner = actorReader.find(ownerId).orElse(null);
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("source", "runtime");
        entry.put("observer", observerId);
        entry.put("subject", ownerId);
        entry.put("topic", "learned_secret");
        entry.put("secretId", secretId);
        entry.put("knownSecretIds", List.of(secretId));
        entry.put("how", str(knowledgeEntry.get("how")));
        entry.put("confidence", "known");
        entry.put("importance", 0.5);
        entry.put("keyEvent", false);
        if (owner != null && knowledgeService.impressionFor(observerId, ownerId) == null) {
            entry.put("knownAs", knowledgeService.displayNameForView(observerId, owner));
        }
        knowledgeService.appendRelationByActorId(observerId, entry, StateData.num(knowledgeEntry.get("turn"), 1));
    }

    private String actorDisplayName(String observerId, String actorId) {
        if (actorId == null || actorId.isBlank()) return PromptLabels.get("secret_knowledge.012");
        ActorView a = actorReader.find(actorId).orElse(null);
        if (a == null) return actorId;
        return observerId == null ? a.name() : knowledgeService.displayNameForView(observerId, a);
    }

    private void addRevealerName(Map<String, Object> out, String observerId, String revealedBy) {
        if (revealedBy == null || revealedBy.isBlank()) return;
        ActorView a = actorReader.find(revealedBy).orElse(null);
        if (a != null) out.put("revealedByName", observerId == null ? a.name() : knowledgeService.displayNameForView(observerId, a));
    }

    private static void copyIfPresent(Map<String, Object> out, Map<?, ?> src, String key) {
        Object v = src.get(key);
        if (v != null) out.put(key, v);
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static String limitText(String s, int max) {
        if (s == null) return "";
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }
}
