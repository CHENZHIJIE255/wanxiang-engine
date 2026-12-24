package com.wanxiang.engine.service.player;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.actor.Belief;
import com.wanxiang.engine.domain.shared.BeliefLayer;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.domain.shared.OwnerType;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.domain.content.TextBlock;
import com.wanxiang.engine.domain.shared.TruthValue;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.store.BeliefStore;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.store.ScenarioContentStore;
import com.wanxiang.engine.scenario.CharacterDef;
import com.wanxiang.engine.service.IdGen;
import com.wanxiang.engine.service.character.CharacterDataSupport;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import com.wanxiang.engine.service.store.FileStore;
import com.wanxiang.engine.service.turn.TurnPipeline;
import com.wanxiang.engine.service.state.ActorData;
import com.wanxiang.engine.service.state.SaveStateData;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 运行时自定义主角覆盖：
 * 静态剧本 scenarios/<id>/ 始终保持原始内容；自定义主角卡写入
 * data/scenarios/<id>/overrides/characters/<actorId>/{public.json,secret.json}，
 * 以及被改名影响的其他角色 overrides/characters/<actorId>/relations.jsonl。
 *
 * 加载优先级：静态剧本 → 运行时存档 → 运行时 overrides（最高，自定义优先）。
 * 在启动、切换读档、回滚、静态同步之后调用 applyActiveOverrides()。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlayerCardOverrideService {

    private final ObjectMapper om;
    private final ScenarioRuntimePaths runtimePaths;
    private final ActorStore actorStore;
    private final BeliefStore beliefStore;
    private final ScenarioContentStore contentStore;
    private final SaveStateStore saveStateStore;
    private final IdGen idGen;
    private final FileStore fileStore;

    public void applyActiveOverrides() {
        try {
            Path overrideRoot = runtimePaths.overridesDir();
            Path chars = overrideRoot.resolve("characters");
            if (!fileStore.isDirectory(chars)) return;
            for (Path dir : fileStore.list(chars).stream().filter(fileStore::isDirectory).sorted().toList()) {
                String actorId = dir.getFileName().toString();
                try {
                    applyCharacterOverride(actorId, dir);
                } catch (Exception e) {
                    log.warn("应用主角运行时覆盖失败（{}）：{}", actorId, e.getMessage());
                }
            }
            applyPlayerSelection();
        } catch (Exception e) {
            log.warn("读取主角运行时覆盖失败：{}", e.getMessage());
        }
    }

    private void applyCharacterOverride(String actorId, Path dir) throws Exception {
        Actor actor = actorStore.findById(actorId).orElse(null);
        Path pubFile = dir.resolve("public.json");
        Path secFile = dir.resolve("secret.json");
        if (fileStore.isRegularFile(pubFile) && fileStore.isRegularFile(secFile)) {
            CharacterDef.PublicFile pub = om.readValue(fileStore.readString(pubFile), CharacterDef.PublicFile.class);
            CharacterDef.SecretFile sec = om.readValue(fileStore.readString(secFile), CharacterDef.SecretFile.class);
            Map<String, Object> pubData = om.convertValue(pub.getData() == null ? new CharacterDef.PublicData() : pub.getData(),
                    om.getTypeFactory().constructMapType(LinkedHashMap.class, String.class, Object.class));
            Map<String, Object> secData = om.convertValue(sec.getData() == null ? new CharacterDef.SecretData() : sec.getData(),
                    om.getTypeFactory().constructMapType(LinkedHashMap.class, String.class, Object.class));
            String name = pub.getName() == null ? "" : pub.getName().trim();
            if (name.isEmpty()) name = actor != null && actor.getName() != null ? actor.getName() : actorId;
            boolean rebuiltOverrideActor = false;
            if (actor == null) {
                // 新增自定义主角等运行时角色：静态剧本里没有，按 override 文件重建（仅限带 control 的完整卡）
                if (pub.getControl() == null || pub.getControl().isBlank()) return;
                rebuiltOverrideActor = true;
                actor = Actor.builder().id(actorId).name(name)
                        .kind(ActorKind.valueOf(pub.getKind() == null || pub.getKind().isBlank() ? "INDIVIDUAL" : pub.getKind()))
                        .control(Control.valueOf(pub.getControl()))
                        .templates(pub.getTemplates() == null ? new ArrayList<>() : new ArrayList<>(pub.getTemplates()))
                        .data(new LinkedHashMap<>())
                        .build();
                actorStore.save(actor);
            }
            Map<String, Object> data = ActorData.of(actor).toMapCopy();
            for (String key : List.of("publicInfo", "secretInfo", "publicName",
                    "role", "aliases", "cover", "known", "gender", "age", "appearance",
                    "stats", "items", "abilities", "motives", "constraints", "agenda")) {
                data.remove(key);
            }
            String publicName = pub.getPublicName() == null ? "" : pub.getPublicName().trim();
            if (publicName.isEmpty()) publicName = name;
            Map<String, Object> pubInfo = new LinkedHashMap<>(pubData);
            pubInfo.put("publicName", publicName);
            Map<String, Object> secInfo = new LinkedHashMap<>(secData);
            secInfo.put("trueName", sec.getTrueName() == null || sec.getTrueName().isBlank() ? name : sec.getTrueName());
            secInfo.put("trueIdentity", sec.getTrueIdentity() == null ? "" : sec.getTrueIdentity());
            data.put("publicInfo", pubInfo);
            data.put("secretInfo", secInfo);
            data.put("publicName", publicName);
            data.put("trueName", secInfo.get("trueName"));
            data.put("trueIdentity", secInfo.get("trueIdentity"));
            for (String key : List.of("role", "aliases", "cover", "known", "gender", "age", "appearance")) {
                if (pubData.containsKey(key)) data.put(key, pubData.get(key));
            }
            for (String key : List.of("stats", "items", "abilities", "motives", "constraints", "agenda")) {
                if (secData.containsKey(key)) data.put(key, secData.get(key));
            }
            if (!(data.get("relations") instanceof List<?>)) data.put("relations", new ArrayList<>());
            if (!(data.get("initialRelations") instanceof List<?>)) data.put("initialRelations", new ArrayList<>());
            if (!(data.get("impressions") instanceof Map<?, ?>)) data.put("impressions", new LinkedHashMap<>());
            actor.setName(name);
            if (pub.getKind() != null && !pub.getKind().isBlank()) actor.setKind(ActorKind.valueOf(pub.getKind()));
            if (pub.getControl() != null && !pub.getControl().isBlank()) actor.setControl(Control.valueOf(pub.getControl()));
            actor.setTemplates(pub.getTemplates() == null ? new ArrayList<>() : new ArrayList<>(pub.getTemplates()));
            actor.setData(data);
            actorStore.save(actor);

            upsertTextBlock(actorId, "persona", str(secData.get("persona")), false);
            upsertTextBlock(actorId, "examples", str(secData.get("examples")), false);
            upsertTextBlock(actorId, "secrets", joinedSecrets(sec.getData()), true);
            if (rebuiltOverrideActor && sec.getBeliefs() != null && !sec.getBeliefs().isEmpty()
                    && beliefStore.findByHolderId(actorId).isEmpty()) {
                for (CharacterDef.BeliefDef b : sec.getBeliefs()) {
                    if (b == null || b.getText() == null || b.getText().isBlank()) continue;
                    beliefStore.save(Belief.builder().id(idGen.next("b")).holderId(actorId)
                            .text(b.getText())
                            .layer(BeliefLayer.valueOf(b.getLayer() == null || b.getLayer().isBlank() ? "CURRENT" : b.getLayer()))
                            .certainty(b.getCertainty())
                            .truthValue(TruthValue.valueOf(b.getTruthValue() == null || b.getTruthValue().isBlank() ? "UNKNOWN" : b.getTruthValue()))
                            .source(b.getSource())
                            .falsifiable(b.getFalsifiable() == null || b.getFalsifiable())
                            .build());
                }
            }
            log.info("已应用运行时主角覆盖：{}（{}）", name, actorId);
        } else if (actor != null && fileStore.isRegularFile(dir.resolve("card.json"))) {
            JsonNode card = om.readTree(fileStore.readString(dir.resolve("card.json")));
            String name = card.path("name").asText(actor.getName());
            if (!name.isBlank()) actor.setName(name);
            if (card.hasNonNull("control") && !card.path("control").asText("").isBlank()) {
                actor.setControl(Control.valueOf(card.path("control").asText()));
            }
            if (card.hasNonNull("kind") && !card.path("kind").asText("").isBlank()) {
                actor.setKind(ActorKind.valueOf(card.path("kind").asText()));
            }
            Map<String, Object> data = ActorData.of(actor).toMapCopy();
            if (card.path("data").isObject()) {
                Map<String, Object> staticData = om.convertValue(card.path("data"),
                        om.getTypeFactory().constructMapType(LinkedHashMap.class, String.class, Object.class));
                data.putAll(staticData);
            }
            actor.setData(data);
            actorStore.save(actor);
            for (String field : List.of("persona", "examples", "secrets")) {
                Path md = dir.resolve(field + ".md");
                if (fileStore.isRegularFile(md)) upsertTextBlock(actorId, field, fileStore.readString(md), "secrets".equals(field));
            }
        }

        // 其他角色/主角的关系种子覆盖：只更新 initialRelations，保留当前运行时 relations/impressions
        Path relFile = dir.resolve("relations.jsonl");
        if (fileStore.isRegularFile(relFile)) {
            List<Map<String, Object>> seed = CharacterDataSupport.parseRelations(om, fileStore.readString(relFile));
            Actor latest = actorStore.findById(actorId).orElse(null);
            if (latest != null) {
                Map<String, Object> data = ActorData.of(latest).toMapCopy();
                data.put("initialRelations", CharacterDataSupport.deepCopyList(om, seed));
                if (!(data.get("relations") instanceof List<?>)) {
                    data.put("relations", CharacterDataSupport.deepCopyList(om, seed));
                    data.put("impressions", CharacterDataSupport.buildImpressions(actorId, seed, 0));
                }
                latest.setData(data);
                actorStore.save(latest);
            }
        }
    }

    // ================= 新增主角（保留原主角）选择元数据 =================

    public static final int SELECTION_FORMAT_VERSION = 1;

    public Path playerSelectionFile() {
        return runtimePaths.overridesDir().resolve("player-selection.json");
    }

    public Map<String, Object> readPlayerSelection() {
        try {
            Path file = playerSelectionFile();
            if (!fileStore.isRegularFile(file)) return null;
            Map<String, Object> m = om.readValue(fileStore.readString(file), new TypeReference<Map<String, Object>>() {});
            if (m == null || m.isEmpty()) return null;
            Object rawVersion = m.get("formatVersion");
            int version = rawVersion instanceof Number n ? n.intValue() : 0;
            if (version > SELECTION_FORMAT_VERSION) {
                log.warn("忽略不支持的新增主角选择格式版本：{}", version);
                return null;
            }
            if (version < SELECTION_FORMAT_VERSION) m.put("formatVersion", SELECTION_FORMAT_VERSION);
            return m;
        } catch (Exception e) {
            log.warn("读取新增主角选择元数据失败：{}", e.getMessage());
            return null;
        }
    }

    public void writePlayerSelection(Map<String, Object> selection) {
        try {
            Path file = playerSelectionFile();
            fileStore.createDirectories(file.getParent());
            Map<String, Object> out = selection == null ? new LinkedHashMap<>() : new LinkedHashMap<>(selection);
            Object rawVersion = out.get("formatVersion");
            int version = rawVersion instanceof Number n ? n.intValue() : 0;
            if (version > SELECTION_FORMAT_VERSION) {
                throw new IllegalArgumentException("Unsupported player selection formatVersion " + version);
            }
            out.put("formatVersion", SELECTION_FORMAT_VERSION);
            fileStore.writeString(file, om.writerWithDefaultPrettyPrinter().writeValueAsString(out) + "\n");
        } catch (Exception e) {
            throw new IllegalStateException("Failed to save player selection: " + e.getMessage(), e);
        }
    }

    public void clearPlayerSelection() {
        try {
            fileStore.deleteIfExists(playerSelectionFile());
        } catch (Exception e) {
            log.warn("清理新增主角选择元数据失败：{}", e.getMessage());
        }
    }

    /** 新增主角模式下，确保自定义角色是唯一 PLAYER、原主角为 AI，并把存档 playerId/队伍对齐到选择元数据 */
    private void applyPlayerSelection() {
        Map<String, Object> sel = readPlayerSelection();
        if (sel == null || !"new".equals(str(sel.get("mode")))) return;
        String customId = str(sel.get("playerId"));
        String originalId = str(sel.get("originalPlayerId"));
        if (customId.isBlank()) return;
        Actor custom = actorStore.findById(customId).orElse(null);
        if (custom == null) {
            log.warn("新增自定义主角角色不存在且无法从 override 重建：{}", customId);
            return;
        }
        boolean dirtyActor = false;
        if (custom.getControl() != Control.PLAYER) {
            custom.setControl(Control.PLAYER);
            dirtyActor = true;
        }
        Actor original = originalId.isBlank() ? null : actorStore.findById(originalId).orElse(null);
        if (original != null && original.getControl() != Control.AI) {
            original.setControl(Control.AI);
            actorStore.save(original);
        }
        if (dirtyActor) actorStore.save(custom);
        SaveState st = saveStateStore.find(TurnPipeline.SLOT).orElse(null);
        if (st == null) return;
        SaveStateData stateData = SaveStateData.of(st);
        boolean changed = false;
        if (!customId.equals(st.getPlayerId())) {
            st.setPlayerId(customId);
            changed = true;
        }
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("mode", "new");
        meta.put("actorId", customId);
        meta.put("originalPlayerId", originalId);
        meta.put("originalName", original != null && original.getName() != null ? original.getName() : str(sel.get("originalName")));
        String keep = str(sel.get("keepOriginalAs"));
        if (keep.isBlank()) keep = "party";
        meta.put("keepOriginalAs", keep);
        if (!meta.equals(stateData.customPlayer())) {
            stateData.customPlayer(meta);
            changed = true;
        }
        if (original != null) {
            List<String> oldParty = stateData.hasParty() ? stateData.party() : null;
            List<String> party = new ArrayList<>(stateData.party());
            boolean hadCustom = party.remove(customId);
            boolean wantParty = "party".equalsIgnoreCase(keep);
            boolean hadOriginal = party.contains(originalId);
            if (wantParty && !hadOriginal) party.add(originalId);
            if (!wantParty && hadOriginal) party.remove(originalId);
            if (hadCustom || wantParty != hadOriginal || !party.equals(oldParty)) {
                stateData.party(party);
                changed = true;
            }
        }
        if (changed) saveStateStore.save(st);
    }

    private void upsertTextBlock(String ownerId, String field, String content, boolean gmOnly) {
        TextBlock tb = contentStore.findTextBlockByOwnerIdAndField(ownerId, field).orElse(null);
        if (content == null || content.isBlank()) {
            if (tb != null) contentStore.deleteTextBlock(tb);
            return;
        }
        if (tb == null) {
            contentStore.saveTextBlock(TextBlock.builder().id(idGen.next("tb")).ownerType(OwnerType.ACTOR)
                    .ownerId(ownerId).field(field).content(content).gmOnly(gmOnly).build());
        } else if (!content.equals(tb.getContent()) || tb.isGmOnly() != gmOnly) {
            tb.setContent(content);
            tb.setGmOnly(gmOnly);
            contentStore.saveTextBlock(tb);
        }
    }

    private static String joinedSecrets(CharacterDef.SecretData data) {
        if (data == null || data.getSecrets() == null) return "";
        StringBuilder sb = new StringBuilder();
        for (CharacterDef.SecretDef s : data.getSecrets()) {
            if (s != null && s.getText() != null && !s.getText().isBlank()) sb.append("- ").append(s.getText()).append("\n");
        }
        return sb.toString();
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static String str(Map<?, ?> m, String key) {
        Object v = m == null ? null : m.get(key);
        return v == null ? "" : String.valueOf(v).trim();
    }
}
