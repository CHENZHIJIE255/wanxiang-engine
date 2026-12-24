package com.wanxiang.engine.service.scenario;

import com.wanxiang.engine.domain.event.Memory;

import com.wanxiang.engine.domain.actor.Actor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.shared.*;
import com.wanxiang.engine.domain.content.TextBlock;
import com.wanxiang.engine.domain.actor.Attitude;
import com.wanxiang.engine.domain.actor.Belief;
import com.wanxiang.engine.domain.event.EventActor;
import com.wanxiang.engine.scenario.CharacterDef;
import com.wanxiang.engine.scenario.ScenarioFileLimits;
import com.wanxiang.engine.scenario.ScenarioPackage;
import com.wanxiang.engine.service.IdGen;
import com.wanxiang.engine.service.character.CharacterDataSupport;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.store.AttitudeStore;
import com.wanxiang.engine.service.store.BeliefStore;
import com.wanxiang.engine.service.store.EventStore;
import com.wanxiang.engine.service.store.FileStore;
import com.wanxiang.engine.service.store.MemoryStore;
import com.wanxiang.engine.service.store.ScenarioContentStore;
import com.wanxiang.engine.service.state.ActorData;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 剧本静态同步：结构化/旧版角色卡、角色文本块与初始信念，并清理已移除固定角色的运行时孤儿记录。 */
@Slf4j
@Service
@RequiredArgsConstructor
class ScenarioCharacterSyncer {

    private final ObjectMapper om;
    private final IdGen idGen;
    private final ActorStore actorStore;
    private final ScenarioContentStore contentStore;
    private final BeliefStore beliefStore;
    private final EventStore eventStore;
    private final MemoryStore memoryStore;
    private final AttitudeStore attitudeStore;
    private final FileStore fileStore;

    void syncCharacters(List<ScenarioPackage.CharacterEntry> characters) throws Exception {
        Set<String> presentIds = new LinkedHashSet<>();
        if (characters != null) {
            for (ScenarioPackage.CharacterEntry entry : characters) {
                String id = trim(entry.isStructured() ? entry.getPublicFile().getId() : entry.getLegacyCard().getId());
                if (id.isEmpty()) throw new IllegalArgumentException("Character is missing id: " + entry.getDir().getFileName());
                if (!presentIds.add(id)) throw new IllegalArgumentException("Duplicate character ID: " + id);
                Actor existing = actorStore.findById(id).orElse(null);
                if (entry.isStructured()) {
                    if (existing == null) loadStructuredCharacter(entry);
                    else syncExistingStructuredCharacter(existing, entry);
                } else {
                    if (existing == null) loadLegacyCharacter(entry);
                    else syncExistingLegacyCharacter(existing, entry);
                }
            }
        }
        for (Actor a : new ArrayList<>(actorStore.findByKind(ActorKind.INDIVIDUAL))) {
            if (a.getControl() == Control.PLAYER || isTransientActor(a)) continue;
            if (!presentIds.contains(a.getId())) {
                for (String field : List.of("persona", "examples", "secrets")) {
                    contentStore.findTextBlockByOwnerIdAndField(a.getId(), field).ifPresent(contentStore::deleteTextBlock);
                }
                cleanupActorRuntimeArtifacts(a.getId());
                actorStore.delete(a);
                log.info("静态同步：已移除固定角色 {}（{}），并清理其事件关联/记忆/信念/态度", a.getName(), a.getId());
            }
        }
    }

    /** 删除固定角色后清理其运行时孤儿记录，避免留下指向不存在角色的 EventActor/Memory/Belief/Attitude */
    private void cleanupActorRuntimeArtifacts(String actorId) {
        if (actorId == null || actorId.isBlank()) return;
        for (EventActor ea : eventStore.findEventActorsByActorId(actorId)) eventStore.deleteEventActor(ea);
        for (Memory m : memoryStore.findByActorIdOrderBySalienceDesc(actorId)) memoryStore.delete(m);
        for (Belief b : beliefStore.findByHolderId(actorId)) beliefStore.delete(b);
        for (Attitude att : attitudeStore.findAll()) {
            if (actorId.equals(att.getObserverId()) || actorId.equals(att.getTargetId())) attitudeStore.delete(att);
        }
    }

    private void loadStructuredCharacter(ScenarioPackage.CharacterEntry entry) throws Exception {
        Path dir = entry.getDir();
        CharacterDef.PublicFile pub = entry.getPublicFile();
        CharacterDef.SecretFile sec = entry.getSecretFile();
        String id = trim(pub.getId());
        String name = trim(pub.getName());
        if (name.isEmpty()) name = id;
        String publicName = trim(pub.getPublicName());
        if (publicName.isEmpty()) publicName = name;
        Map<String, Object> pubData = toMap(pub.getData() == null ? new CharacterDef.PublicData() : pub.getData());
        Map<String, Object> secData = toMap(sec.getData() == null ? new CharacterDef.SecretData() : sec.getData());
        Map<String, Object> data = new LinkedHashMap<>(secData);
        Map<String, Object> publicInfo = new LinkedHashMap<>(pubData);
        publicInfo.put("publicName", publicName);
        Map<String, Object> secretInfo = new LinkedHashMap<>(secData);
        secretInfo.put("trueName", sec.getTrueName() == null || sec.getTrueName().isBlank() ? name : sec.getTrueName());
        secretInfo.put("trueIdentity", nz(sec.getTrueIdentity()));
        data.put("publicInfo", publicInfo);
        data.put("secretInfo", secretInfo);
        data.put("publicName", publicName);
        for (String key : List.of("role", "regionId", "aliases", "cover", "known", "gender", "age", "appearance")) {
            if (pubData.containsKey(key)) data.put(key, pubData.get(key));
        }
        List<Map<String, Object>> rels = parseRelationsFile(dir.resolve("relations.jsonl"));
        data.put("relations", CharacterDataSupport.deepCopyList(om, rels));
        data.put("initialRelations", CharacterDataSupport.deepCopyList(om, rels));
        data.put("impressions", CharacterDataSupport.buildImpressions(id, rels, 0));

        Actor actor = Actor.builder().id(id).name(name)
                .kind(ActorKind.valueOf(defaultIfBlank(pub.getKind(), "INDIVIDUAL")))
                .control(notBlank(pub.getControl()) ? Control.valueOf(pub.getControl()) : null)
                .templates(templateList(pub.getTemplates()))
                .data(data)
                .build();
        actorStore.save(actor);

        upsertCharacterTextBlock(id, "persona", sec.getData() == null ? "" : trim(sec.getData().getPersona()), false);
        upsertCharacterTextBlock(id, "examples", sec.getData() == null ? "" : trim(sec.getData().getExamples()), false);
        upsertCharacterTextBlock(id, "secrets", joinedSecrets(sec.getData()), true);
        saveBeliefs(id, sec.getBeliefs());
    }

    private void syncExistingStructuredCharacter(Actor actor, ScenarioPackage.CharacterEntry entry) throws Exception {
        String id = actor.getId();
        CharacterDef.PublicFile pub = entry.getPublicFile();
        CharacterDef.SecretFile sec = entry.getSecretFile();
        Map<String, Object> pubData = toMap(pub.getData() == null ? new CharacterDef.PublicData() : pub.getData());
        Map<String, Object> secData = toMap(sec.getData() == null ? new CharacterDef.SecretData() : sec.getData());
        Map<String, Object> data = ActorData.of(actor).toMapCopy();
        for (String key : List.of("publicInfo", "secretInfo", "publicName", "regionId",
                "role", "aliases", "cover", "known", "gender", "age", "appearance",
                "stats", "items", "abilities", "motives", "constraints", "agenda")) {
            data.remove(key);
        }
        String name = trim(pub.getName());
        if (name.isEmpty()) name = actor.getName() == null || actor.getName().isBlank() ? id : actor.getName();
        String publicName = trim(pub.getPublicName());
        if (publicName.isEmpty()) publicName = name;
        Map<String, Object> pubInfo = new LinkedHashMap<>(pubData);
        pubInfo.put("publicName", publicName);
        Map<String, Object> secInfo = new LinkedHashMap<>(secData);
        secInfo.put("trueName", sec.getTrueName() == null || sec.getTrueName().isBlank() ? name : sec.getTrueName());
        secInfo.put("trueIdentity", nz(sec.getTrueIdentity()));
        data.put("publicInfo", pubInfo);
        data.put("secretInfo", secInfo);
        data.put("publicName", publicName);
        for (String key : List.of("role", "regionId", "aliases", "cover", "known", "gender", "age", "appearance")) {
            if (pubData.containsKey(key)) data.put(key, pubData.get(key));
        }
        for (String key : List.of("stats", "items", "abilities", "motives", "constraints", "agenda")) {
            if (secData.containsKey(key)) data.put(key, secData.get(key));
        }
        List<Map<String, Object>> seedRels = parseRelationsFile(entry.getDir().resolve("relations.jsonl"));
        data.put("initialRelations", CharacterDataSupport.deepCopyList(om, seedRels));
        if (!(data.get("relations") instanceof List<?>)) data.put("relations", CharacterDataSupport.deepCopyList(om, seedRels));
        if (!(data.get("impressions") instanceof Map<?, ?>)) {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> curRels = data.get("relations") instanceof List<?> l
                    ? (List<Map<String, Object>>) l : new ArrayList<>();
            Map<String, Object> imp = CharacterDataSupport.buildImpressions(id, curRels, 0);
            data.put("impressions", imp);
        }
        actor.setName(name);
        actor.setKind(ActorKind.valueOf(defaultIfBlank(pub.getKind(), actor.getKind() == null ? "INDIVIDUAL" : actor.getKind().name())));
        if (notBlank(pub.getControl())) actor.setControl(Control.valueOf(pub.getControl()));
        actor.setTemplates(templateList(pub.getTemplates()));
        actor.setData(data);
        actorStore.save(actor);

        upsertCharacterTextBlock(id, "persona", trim(secData.get("persona") == null ? null : String.valueOf(secData.get("persona"))), false);
        upsertCharacterTextBlock(id, "examples", trim(secData.get("examples") == null ? null : String.valueOf(secData.get("examples"))), false);
        upsertCharacterTextBlock(id, "secrets", joinedSecrets(sec.getData()), true);
    }

    private void loadLegacyCharacter(ScenarioPackage.CharacterEntry entry) throws Exception {
        Path dir = entry.getDir();
        CharacterDef.LegacyCard card = entry.getLegacyCard();
        String id = trim(card.getId());
        String name = trim(card.getName());
        if (name.isEmpty()) name = id;
        Actor actor = Actor.builder()
                .id(id)
                .name(name)
                .kind(ActorKind.valueOf(defaultIfBlank(card.getKind(), "INDIVIDUAL")))
                .control(notBlank(card.getControl()) ? Control.valueOf(card.getControl()) : null)
                .templates(templateList(card.getTemplates()))
                .data(card.getData() == null ? new LinkedHashMap<>() : new LinkedHashMap<>(card.getData()))
                .build();
        actorStore.save(actor);
        for (String field : List.of("persona", "examples", "secrets")) {
            upsertCharacterTextBlock(id, field, readMd(dir.resolve(field + ".md")), "secrets".equals(field));
        }
        saveBeliefs(id, card.getBeliefs());
    }

    private void syncExistingLegacyCharacter(Actor actor, ScenarioPackage.CharacterEntry entry) throws Exception {
        String id = actor.getId();
        CharacterDef.LegacyCard card = entry.getLegacyCard();
        String name = trim(card.getName());
        Map<String, Object> data = ActorData.of(actor).toMapCopy();
        for (String key : List.of("publicInfo", "secretInfo", "publicName")) data.remove(key);
        if (card.getData() != null) data.putAll(card.getData());
        actor.setName(name.isEmpty() ? id : name);
        actor.setKind(ActorKind.valueOf(defaultIfBlank(card.getKind(), "INDIVIDUAL")));
        if (notBlank(card.getControl())) actor.setControl(Control.valueOf(card.getControl()));
        actor.setTemplates(templateList(card.getTemplates()));
        actor.setData(data);
        actorStore.save(actor);
        for (String field : List.of("persona", "examples", "secrets")) {
            Path md = entry.getDir().resolve(field + ".md");
            String content = fileStore.isRegularFile(md) ? readMd(md) : "";
            upsertCharacterTextBlock(id, field, content, "secrets".equals(field));
        }
    }

    private void saveBeliefs(String holderId, List<CharacterDef.BeliefDef> beliefs) {
        for (Belief old : beliefStore.findByHolderId(holderId)) beliefStore.delete(old);
        if (beliefs == null) return;
        for (CharacterDef.BeliefDef b : beliefs) {
            beliefStore.save(Belief.builder().id(idGen.next("b")).holderId(holderId)
                    .text(nz(b.getText()))
                    .layer(BeliefLayer.valueOf(defaultIfBlank(b.getLayer(), "CURRENT")))
                    .certainty(b.getCertainty())
                    .truthValue(TruthValue.valueOf(defaultIfBlank(b.getTruthValue(), "UNKNOWN")))
                    .source(b.getSource())
                    .falsifiable(b.getFalsifiable() == null || b.getFalsifiable())
                    .build());
        }
    }

    private static String joinedSecrets(CharacterDef.SecretData data) {
        if (data == null || data.getSecrets() == null) return "";
        StringBuilder sb = new StringBuilder();
        for (CharacterDef.SecretDef s : data.getSecrets()) {
            if (s != null && notBlank(s.getText())) sb.append("- ").append(s.getText()).append("\n");
        }
        return sb.toString();
    }

    private void upsertCharacterTextBlock(String ownerId, String field, String content, boolean gmOnly) {
        TextBlock tb = contentStore.findTextBlockByOwnerIdAndField(ownerId, field).orElse(null);
        if (content == null || content.isBlank()) {
            if (tb != null) contentStore.deleteTextBlock(tb);
            return;
        }
        if (tb == null) {
            saveTextBlock(ownerId, field, content, gmOnly);
            return;
        }
        if (!content.equals(tb.getContent()) || tb.isGmOnly() != gmOnly) {
            tb.setContent(content);
            tb.setGmOnly(gmOnly);
            contentStore.saveTextBlock(tb);
        }
    }

    private void saveTextBlock(String ownerId, String field, String content, boolean gmOnly) {
        if (content == null || content.isBlank()) return;
        contentStore.saveTextBlock(TextBlock.builder().id(idGen.next("tb"))
                .ownerType(OwnerType.ACTOR).ownerId(ownerId).field(field)
                .content(content).gmOnly(gmOnly).build());
    }

    private static boolean isTransientActor(Actor a) {
        return a != null && ActorData.of(a).transientActor();
    }

    private static List<String> templateList(List<String> raw) {
        List<String> out = new ArrayList<>();
        if (raw != null) for (String t : raw) if (notBlank(t)) out.add(t.trim());
        return out;
    }

    private java.util.List<Map<String, Object>> parseRelationsFile(Path file) throws Exception {
        if (!fileStore.exists(file)) return new ArrayList<>();
        return CharacterDataSupport.parseRelations(om, fileStore.readString(file));
    }

    private String readMd(Path md) throws Exception {
        return fileStore.isRegularFile(md) ? ScenarioFileLimits.readText(fileStore, md, "character file " + md.getFileName()) : "";
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> toMap(Object bean) {
        if (bean == null) return new LinkedHashMap<>();
        return om.convertValue(bean, om.getTypeFactory().constructMapType(LinkedHashMap.class, String.class, Object.class));
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static String defaultIfBlank(String s, String def) {
        return s == null || s.isBlank() ? def : s;
    }
}
