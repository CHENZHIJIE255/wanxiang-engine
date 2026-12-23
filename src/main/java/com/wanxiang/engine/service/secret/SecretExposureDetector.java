package com.wanxiang.engine.service.secret;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.entity.Actor;
import com.wanxiang.engine.entity.ActorKind;
import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.repo.ActorRepo;
import com.wanxiang.engine.service.ActorDirectory;
import com.wanxiang.engine.service.StateData;
import com.wanxiang.engine.service.character.CharacterAgentService;
import com.wanxiang.engine.service.character.CharacterViewBuilder;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 秘密暴露检测器：
 * 1) 角色 Agent 调用前，扫描本回合所有角色 fact 与玩家行动原文；
 * 2) 角色 Agent 输出通过校验后，扫描其公开发言；
 * 只负责构造/合并 exposure 记录，不写存档、不写文件。
 */
@Service
@RequiredArgsConstructor
public class SecretExposureDetector {

    private final ActorRepo actorRepo;
    private final ActorDirectory actorDirectory;
    private final KnowledgeService knowledgeService;
    private final CharacterViewBuilder viewBuilder;

    /** 在角色 Agent 调用前计算本回合 fact/主角行动里公开暴露的秘密（任意角色 fact 均可作为揭示来源） */
    public List<Map<String, Object>> detectFromFactsAndInput(SaveState st, String playerInput, JsonNode facts, JsonNode factRoot) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (st == null || st.getPlayerId() == null || st.getPlayerId().isBlank()) return out;
        String playerId = st.getPlayerId();
        Actor player = actorRepo.findById(playerId).orElse(null);
        if (player == null) return out;
        List<String> present = new ArrayList<>(presentActorIds(st, facts, factRoot));
        String input = playerInput == null ? "" : playerInput;
        List<Actor> validIndividuals = validIndividuals(st);

        Map<String, Map<String, Object>> builders = new LinkedHashMap<>();
        Map<String, LinkedHashSet<String>> heardMap = new LinkedHashMap<>();

        // 1) 所有角色 facts 中的秘密揭示
        if (facts != null && facts.isArray()) {
            for (JsonNode f : facts) {
                String actorId = f.path("actor").asText("");
                Actor speaker = actorRepo.findById(actorId).orElse(null);
                if (speaker == null) continue;
                String vis = f.path("visible").asText("full");
                String search = "partial".equals(vis)
                        ? f.path("player_sees").asText("")
                        : (f.path("did").asText("") + " " + f.path("result").asText("") + " " + f.path("player_sees").asText(""));
                if (search.isBlank()) continue;
                for (Map<String, Object> secret : knowledgeService.allSecretDescriptors()) {
                    String sid = String.valueOf(secret.get("id"));
                    if (sid.isBlank() || String.valueOf(secret.get("ownerId")).equals("null")) continue;
                    String hit = SecretMatcher.findHit(search, secret);
                    if (hit == null) continue;
                    String key = sid + "|" + speaker.getId();
                    Map<String, Object> b = builders.computeIfAbsent(key, k -> newExposureBuilder(st, secret, speaker.getId(), present));
                    addSource(b, "fact");
                    if (b.get("matched") == null) b.put("matched", hit);
                    LinkedHashSet<String> heard = heardMap.computeIfAbsent(key, k -> new LinkedHashSet<>());
                    boolean hasPerceived = f.path("perceived_by").isArray();
                    if (hasPerceived) {
                        for (Actor observer : validIndividuals) {
                            if (observer.getId().equals(speaker.getId())) continue;
                            if (KnowledgeService.perceivesFact(observer, f)) heard.add(observer.getId());
                        }
                    } else {
                        for (String id : present) {
                            if (id.equals(speaker.getId())) continue;
                            Actor observer = actorRepo.findById(id).orElse(null);
                            if (observer != null && KnowledgeService.perceivesFact(observer, f)) heard.add(id);
                        }
                    }
                }
            }
        }

        // 2) 主角行动原文里的秘密披露：只有玩家确实获授权知道该秘密（自己的秘密/已知者/已获知）才算正式暴露；
        //    未授权的“瞎猜/二周目剧透/无证据指控”由 SecretClaimService 记为 unverified claim，不授予任何角色秘密知识。
        Set<String> playerAuthorized = knowledgeService.authorizedSecretIds(playerId, st);
        for (Map<String, Object> secret : knowledgeService.allSecretDescriptors()) {
            String sid = String.valueOf(secret.get("id"));
            if (sid.isBlank() || String.valueOf(secret.get("ownerId")).equals("null")) continue;
            if (!playerAuthorized.contains(sid)) continue;
            String inputHit = SecretMatcher.findHit(input, secret);
            if (inputHit == null) continue;
            String key = sid + "|" + playerId;
            Map<String, Object> b = builders.computeIfAbsent(key, k -> newExposureBuilder(st, secret, playerId, present));
            addSource(b, "player_input");
            if (b.get("matched") == null) b.put("matched", inputHit);
            LinkedHashSet<String> heard = heardMap.computeIfAbsent(key, k -> new LinkedHashSet<>());
            for (Actor observer : validIndividuals) {
                if (observer.getId().equals(playerId)) continue;
                if (KnowledgeService.perceivesPlayerActionFully(observer, playerId, facts)) heard.add(observer.getId());
            }
        }

        for (Map.Entry<String, Map<String, Object>> en : builders.entrySet()) {
            Map<String, Object> b = en.getValue();
            LinkedHashSet<String> heard = heardMap.getOrDefault(en.getKey(), new LinkedHashSet<>());
            String revealer = String.valueOf(b.get("revealedBy"));
            List<String> orderedHeard = new ArrayList<>();
            // 先按在场顺序排列，再补上明确在 fact.perceived_by 中但不在 present 名单里的感知者（例如远程通讯/特定听者）
            for (String id : present) if (!id.equals(revealer) && heard.contains(id)) orderedHeard.add(id);
            for (String id : heard) if (!id.equals(revealer) && !orderedHeard.contains(id)) orderedHeard.add(id);
            b.put("heardBy", orderedHeard);
            out.add(b);
        }
        return out;
    }

    /** 已通过校验的角色 Agent 台词/动作公开说出秘密时，生成额外 exposure */
    public List<Map<String, Object>> detectFromAgentOutputs(SaveState st, List<CharacterAgentService.AgentContribution> contributions,
                                                            JsonNode facts, JsonNode factRoot) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (st == null || contributions == null || contributions.isEmpty()) return out;
        List<String> present = new ArrayList<>(sceneActorIds(st, facts, factRoot, contributions));
        for (CharacterAgentService.AgentContribution c : contributions) {
            String text = (c.speech() == null ? "" : c.speech()) + " " + (c.action() == null ? "" : c.action());
            if (text.isBlank()) continue;
            Actor speaker = actorRepo.findById(c.actorId()).orElse(null);
            if (speaker == null) continue;
            for (Map<String, Object> secret : knowledgeService.allSecretDescriptors()) {
                String sid = String.valueOf(secret.get("id"));
                if (sid.isBlank() || String.valueOf(secret.get("ownerId")).equals("null")) continue;
                String hit = SecretMatcher.findHit(text, secret);
                if (hit == null) continue;
                Map<String, Object> b = newExposureBuilder(st, secret, speaker.getId(), present);
                addSource(b, "agent_output");
                b.put("matched", hit);
                List<String> heard = new ArrayList<>();
                for (String id : present) if (!id.equals(speaker.getId())) heard.add(id);
                b.put("heardBy", heard);
                out.add(b);
            }
        }
        return out;
    }

    /** 合并两批 exposure：同一 secretId + revealedBy 合并 sources / present / heardBy */
    public List<Map<String, Object>> combineExposures(List<Map<String, Object>> base, List<Map<String, Object>> more) {
        Map<String, Map<String, Object>> byKey = new LinkedHashMap<>();
        List<Map<String, Object>> all = new ArrayList<>();
        if (base != null) all.addAll(base);
        if (more != null) all.addAll(more);
        for (Map<String, Object> e : all) {
            if (e == null) continue;
            String key = e.get("secretId") + "|" + e.get("revealedBy");
            Map<String, Object> existing = byKey.get(key);
            if (existing == null) {
                Map<String, Object> copy = new LinkedHashMap<>(e);
                copy.put("sources", new ArrayList<>(SecretStateStore.stringList(e.get("sources"))));
                copy.put("present", new ArrayList<>(SecretStateStore.stringList(e.get("present"))));
                copy.put("heardBy", new ArrayList<>(SecretStateStore.stringList(e.get("heardBy"))));
                byKey.put(key, copy);
                continue;
            }
            for (String s : SecretStateStore.stringList(e.get("sources"))) {
                List<String> sources = SecretStateStore.stringList(existing.get("sources"));
                if (!sources.contains(s)) sources.add(s);
                existing.put("sources", sources);
            }
            for (String field : List.of("present", "heardBy")) {
                List<String> merged = SecretStateStore.stringList(existing.get(field));
                for (String id : SecretStateStore.stringList(e.get(field))) if (!merged.contains(id)) merged.add(id);
                existing.put(field, merged);
            }
            if (existing.get("matched") == null && e.get("matched") != null) existing.put("matched", e.get("matched"));
        }
        return new ArrayList<>(byKey.values());
    }

    /** 本回合在场角色：主角 + 随行队友/临时同行者 + GM 选中 character_agents + facts 中出现者；排除远程/离场/死亡/被擒 */
    public LinkedHashSet<String> presentActorIds(SaveState st, JsonNode facts, JsonNode factRoot) {
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        ids.add(st.getPlayerId());
        ids.addAll(viewBuilder.onSceneActorIds(st));
        if (factRoot != null) {
            JsonNode explicit = factRoot.path("character_agents");
            if (!explicit.isArray()) explicit = factRoot.path("deltas").path("character_agents");
            if (explicit.isArray()) {
                for (JsonNode n : explicit) {
                    Actor a = actorDirectory.find(n.asText(""));
                    if (a != null) ids.add(a.getId());
                }
            }
        }
        if (facts != null && facts.isArray()) {
            for (JsonNode f : facts) {
                Actor a = actorRepo.findById(f.path("actor").asText("")).orElse(null);
                if (a != null) ids.add(a.getId());
            }
        }
        Map<?, ?> status = st.getData().get("npcStatus") instanceof Map<?, ?> m ? m : Map.of();
        LinkedHashSet<String> present = new LinkedHashSet<>();
        for (String id : ids) {
            Actor a = actorRepo.findById(id).orElse(null);
            if (a == null) continue;
            if (a.getId().equals(st.getPlayerId())) { present.add(id); continue; }
            if (a.getKind() != ActorKind.INDIVIDUAL) continue;
            if (viewBuilder.isRemoteActor(a)) continue;
            if (isUnavailable(status.get(a.getName()))) continue;
            present.add(id);
        }
        return present;
    }

    // ================= 内部工具 =================

    private List<Actor> validIndividuals(SaveState st) {
        Map<?, ?> npcStatus = st.getData().get("npcStatus") instanceof Map<?, ?> m ? m : Map.of();
        List<Actor> out = new ArrayList<>();
        for (Actor a : actorRepo.findAll()) {
            if (a.getKind() != ActorKind.INDIVIDUAL) continue;
            if (isUnavailable(npcStatus.get(a.getName()))) continue;
            out.add(a);
        }
        return out;
    }

    private static boolean isUnavailable(Object status) {
        return "captured".equals(status) || "dead".equals(status) || "left".equals(status);
    }

    private LinkedHashSet<String> sceneActorIds(SaveState st, JsonNode facts, JsonNode factRoot,
                                                List<CharacterAgentService.AgentContribution> contributions) {
        LinkedHashSet<String> present = new LinkedHashSet<>(presentActorIds(st, null, factRoot));
        Set<String> speakerIds = new LinkedHashSet<>();
        Map<?, ?> status = st.getData().get("npcStatus") instanceof Map<?, ?> m ? m : Map.of();
        if (contributions != null) {
            for (CharacterAgentService.AgentContribution c : contributions) {
                speakerIds.add(c.actorId());
                Actor a = actorRepo.findById(c.actorId()).orElse(null);
                if (a == null || a.getKind() != ActorKind.INDIVIDUAL) continue;
                if (a.getId().equals(st.getPlayerId())) continue;
                if (viewBuilder.isRemoteActor(a)) continue;
                if (isUnavailable(status.get(a.getName()))) continue;
                present.add(a.getId());
            }
        }
        if (facts != null && facts.isArray()) {
            for (JsonNode f : facts) {
                LinkedHashSet<String> idsInFact = new LinkedHashSet<>();
                Actor fa = actorRepo.findById(f.path("actor").asText("")).orElse(null);
                if (fa != null) idsInFact.add(fa.getId());
                if (f.path("perceived_by").isArray()) {
                    for (JsonNode n : f.path("perceived_by")) {
                        Actor pa = actorDirectory.find(n.asText(""));
                        if (pa != null) idsInFact.add(pa.getId());
                    }
                }
                boolean linked = idsInFact.contains(st.getPlayerId()) || idsInFact.stream().anyMatch(speakerIds::contains);
                if (!linked) continue;
                for (String id : idsInFact) {
                    Actor a = actorRepo.findById(id).orElse(null);
                    if (a == null || a.getKind() != ActorKind.INDIVIDUAL) continue;
                    if (viewBuilder.isRemoteActor(a)) continue;
                    if (isUnavailable(status.get(a.getName()))) continue;
                    present.add(id);
                }
            }
        }
        return present;
    }

    private Map<String, Object> newExposureBuilder(SaveState st, Map<String, Object> secret, String revealedBy, List<String> present) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("turn", StateData.turnNo(st) + 1);
        e.put("day", st.getDay());
        e.put("hour", st.getHour());
        e.put("minute", st.getMinute());
        e.put("secretId", String.valueOf(secret.get("id")));
        e.put("ownerId", String.valueOf(secret.get("ownerId")));
        e.put("secretText", secret.get("text") == null ? "" : String.valueOf(secret.get("text")));
        e.put("keywords", new ArrayList<>(SecretMatcher.keywordsOf(secret)));
        e.put("revealedBy", revealedBy);
        e.put("revealedByName", actorRepo.findById(revealedBy).map(Actor::getName).orElse(revealedBy));
        e.put("matched", null);
        e.put("sources", new ArrayList<String>());
        e.put("present", new ArrayList<>(present));
        e.put("heardBy", new ArrayList<String>());
        return e;
    }

    @SuppressWarnings("unchecked")
    private void addSource(Map<String, Object> builder, String source) {
        List<String> sources = builder.get("sources") instanceof List<?> l ? (List<String>) l : new ArrayList<>();
        if (!sources.contains(source)) sources.add(source);
        builder.put("sources", sources);
    }
}
