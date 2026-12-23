package com.wanxiang.engine.service.player;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.entity.Actor;
import com.wanxiang.engine.entity.ActorKind;
import com.wanxiang.engine.entity.Belief;
import com.wanxiang.engine.entity.BeliefLayer;
import com.wanxiang.engine.entity.Control;
import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.entity.TextBlock;
import com.wanxiang.engine.entity.TruthValue;
import com.wanxiang.engine.repo.ActorRepo;
import com.wanxiang.engine.repo.BeliefRepo;
import com.wanxiang.engine.repo.SaveRepo;
import com.wanxiang.engine.repo.TextBlockRepo;
import com.wanxiang.engine.service.IdGen;
import com.wanxiang.engine.service.character.CharacterDataSupport;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import com.wanxiang.engine.service.turn.TurnPipeline;
import com.wanxiang.engine.service.turn.TurnSnapshotService;
import com.wanxiang.engine.service.state.SaveStateData;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 开局自定义主角卡：只写入运行时 overrides 与数据库，不再修改静态剧本目录，并初始化随身物品 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlayerCardService {

    private final ObjectMapper om;
    private final ActorRepo actorRepo;
    private final TextBlockRepo textBlockRepo;
    private final BeliefRepo beliefRepo;
    private final SaveRepo saveRepo;
    private final IdGen idGen;
    private final TurnSnapshotService turnSnapshotService;
    private final ScenarioRuntimePaths runtimePaths;
    private final TurnPipeline turnPipeline;
    private final PlayerCardOverrideService playerCardOverrideService;
    private final PlayerCardOptionsService playerCardOptionsService;
    private final PlayerCardViewBuilder viewBuilder;
    private final PlayerCardValidationService validation;
    private final PlayerCardOverrideWriter overrideWriter;

    public Map<String, Object> getCard() {
        SaveState st = saveRepo.findById(TurnPipeline.SLOT)
                .orElseThrow(() -> new IllegalStateException("No save found; start or import a scenario first"));
        Actor player = actorRepo.findById(st.getPlayerId())
                .orElseThrow(() -> new IllegalStateException("Protagonist character card not found: " + st.getPlayerId()));
        boolean customActive = playerCardOptionsService.isActiveCustom(st);
        Map<String, Object> view = viewBuilder.toView(player, customActive);
        // 预设状态下也把当前预设角色列入可选项：自定义新增后他/她会保留为 NPC/队友
        view.put("options", playerCardOptionsService.buildOptions(customActive ? player.getId() : null));
        return playerCardOptionsService.withMode(view, st);
    }

    /** 写主角卡会改动静态文件/DB/turn0 快照，复用回合锁，避免与回合或剧本切换并发 */
    public Map<String, Object> saveCard(Map<String, Object> req) throws Exception {
        return turnPipeline.withTurnLock(() -> doSaveCard(req));
    }

    private Map<String, Object> doSaveCard(Map<String, Object> req) throws Exception {
        SaveState st = saveRepo.findById(TurnPipeline.SLOT)
                .orElseThrow(() -> new IllegalStateException("No save found; start or import a scenario first"));
        if (SaveStateData.of(st).turnNo() > 0 || SaveStateData.of(st).ending() != null) {
            throw new IllegalArgumentException("The protagonist card can only be edited at turn 0; reset the game first");
        }
        String requestedMode = PlayerCardValidationService.str(req, "mode", "replace").toLowerCase(Locale.ROOT);
        Map<String, Object> selection = playerCardOverrideService.readPlayerSelection();
        boolean activeNew = selection != null && "new".equals(PlayerCardValidationService.str(selection, "mode", ""));
        if ("restore".equals(requestedMode)) return doRestoreOriginal(st);
        if ("new".equals(requestedMode) || activeNew) {
            return doSaveNewProtagonist(st, req, activeNew ? selection : null);
        }
        return doSaveExistingProtagonist(st, req);
    }

    private Map<String, Object> doSaveExistingProtagonist(SaveState st, Map<String, Object> req) throws Exception {
        String playerId = st.getPlayerId();
        Actor player = actorRepo.findById(playerId)
                .orElseThrow(() -> new IllegalStateException("Protagonist character card not found: " + playerId));
        Path staticCharDir = overrideWriter.findCharacterDir(playerId);
        Path overrideRoot = runtimePaths.overridesDir();
        Path writeDir = PlayerCardOverrideWriter.characterOverrideDir(overrideRoot, playerId);
        boolean existingOverride = Files.exists(writeDir.resolve("public.json")) && Files.exists(writeDir.resolve("secret.json"));
        Path readDir = existingOverride ? writeDir : staticCharDir;
        boolean newFormat = Files.exists(staticCharDir.resolve("public.json")) && Files.exists(staticCharDir.resolve("secret.json"));
        Files.createDirectories(writeDir);

        Map<String, Object> existing = player.getData() == null ? new LinkedHashMap<>() : player.getData();
        String oldName = player.getName();
        String name = PlayerCardValidationService.str(req, "name", oldName);
        String role = PlayerCardValidationService.str(req, "role", PlayerCardValidationService.str(existing, "role", ""));
        if (name.isBlank()) throw new IllegalArgumentException("Name is required");
        if (role.isBlank()) throw new IllegalArgumentException("Role/occupation is required");
        if (name.length() > 40) throw new IllegalArgumentException("Name must be at most 40 characters");
        if (role.length() > 200) throw new IllegalArgumentException("Role/occupation must be at most 200 characters");
        validation.ensureNameAvailable(playerId, name);

        String gender = PlayerCardValidationService.limit(PlayerCardValidationService.str(req, "gender", PlayerCardValidationService.str(existing, "gender", "")), 20, "Gender");
        String age = PlayerCardValidationService.limit(PlayerCardValidationService.str(req, "age", PlayerCardValidationService.str(existing, "age", "")), 20, "Age");
        String appearance = PlayerCardValidationService.limit(PlayerCardValidationService.str(req, "appearance", PlayerCardValidationService.str(existing, "appearance", "")), 600, "Appearance");
        String currentGoal = PlayerCardValidationService.limit(PlayerCardValidationService.str(req, "currentGoal", PlayerCardValidationService.currentGoal(existing)), 500, "Current goal");
        List<String> abilities = PlayerCardValidationService.list(req, "abilities", 20, 80, "Abilities");
        List<String> items = PlayerCardValidationService.list(req, "items", 20, 80, "Items");
        List<String> constraints = PlayerCardValidationService.list(req, "constraints", 20, 100, "Constraints");
        String coverName = PlayerCardValidationService.limit(PlayerCardValidationService.str(req, "coverName", PlayerCardValidationService.coverField(existing, "name")), 100, "Cover name");
        String coverJob = PlayerCardValidationService.limit(PlayerCardValidationService.str(req, "coverJob", PlayerCardValidationService.coverField(existing, "job")), 150, "Cover job");
        String coverLanguage = PlayerCardValidationService.limit(PlayerCardValidationService.str(req, "coverLanguage", PlayerCardValidationService.coverField(existing, "language")), 150, "Language/accent");
        List<String> coverDocs = PlayerCardValidationService.list(req, "coverDocuments", 12, 80, "Cover documents");

        String persona = PlayerCardValidationService.str(req, "persona", "");
        if (persona.isBlank()) {
            TextBlock oldPersona = textBlockRepo.findByOwnerIdAndField(playerId, "persona").orElse(null);
            persona = oldPersona == null ? "" : oldPersona.getContent();
            if (persona.isBlank()) persona = "# " + name + "\n\n" + role + "\n";
        }
        if (persona.length() > 4000) throw new IllegalArgumentException("Persona/background must be at most 4000 characters");
        if (!oldName.isBlank() && !oldName.equals(name)) persona = persona.replace(oldName, name);

        // ---- 文件：card.json（旧格式）或 public.json + secret.json（新格式）----
        ObjectNode card;
        if (newFormat) {
            card = om.createObjectNode();
            card.put("id", playerId);
            card.put("name", name);
            ObjectNode baseData = card.putObject("data");
            Map<String, Object> src = new LinkedHashMap<>(player.getData() == null ? Map.of() : player.getData());
            for (String internal : List.of("publicInfo", "secretInfo", "relations", "impressions", "publicName")) src.remove(internal);
            baseData.setAll((ObjectNode) om.valueToTree(src));
        } else {
            JsonNode oldCard = om.readTree(readDir.resolve("card.json").toFile());
            card = oldCard.isObject() ? (ObjectNode) oldCard : om.createObjectNode();
            card.put("id", playerId);
            card.put("name", name);
        }
        if (card.path("kind").asText("").isBlank()) card.put("kind", "INDIVIDUAL");
        if (card.path("control").asText("").isBlank()) card.put("control", "PLAYER");
        ObjectNode data = card.path("data").isObject() ? (ObjectNode) card.get("data") : card.putObject("data");
        boolean roleChanged = !role.equals(PlayerCardValidationService.str(existing, "role", ""));
        data.put("role", role);
        if (!gender.isBlank()) data.put("gender", gender); else data.remove("gender");
        if (!age.isBlank()) data.put("age", age); else data.remove("age");
        if (!appearance.isBlank()) data.put("appearance", appearance); else data.remove("appearance");
        ArrayNode ab = data.putArray("abilities");
        for (String s : abilities) ab.add(s);
        ArrayNode itemsNode = data.putArray("items");
        int idx = 1;
        for (String s : items) {
            ObjectNode item = itemsNode.addObject();
            item.put("id", "i_custom_" + idx++);
            item.put("name", s);
        }
        ObjectNode motives = data.path("motives").isObject() ? (ObjectNode) data.get("motives") : data.putObject("motives");
        ObjectNode current = motives.path("current").isObject() ? (ObjectNode) motives.get("current") : motives.putObject("current");
        if (!currentGoal.isBlank()) {
            current.put("text", currentGoal);
            if (!current.has("weight")) current.put("weight", 50);
        }
        ArrayNode cstr = data.putArray("constraints");
        for (String s : constraints) cstr.add(s);
        ObjectNode cover = data.path("cover").isObject() ? (ObjectNode) data.get("cover") : data.putObject("cover");
        cover.put("name", coverName);
        cover.put("job", coverJob);
        cover.put("language", coverLanguage);
        if (!appearance.isBlank()) cover.put("appearance", appearance);
        ArrayNode docs = cover.putArray("documents");
        for (String s : coverDocs) docs.add(s);
        ArrayNode aliases = data.putArray("aliases");
        LinkedHashSet<String> aliasSet = new LinkedHashSet<>();
        aliasSet.add(name);
        if (!coverName.isBlank()) {
            aliasSet.add(coverName);
            String base = coverName.replaceAll("[（(].*$", "").trim();
            if (!base.isBlank()) aliasSet.add(base);
        }
        for (String s : aliasSet) aliases.add(s);
        data.put("known", true);
        if (!data.has("stats")) {
            ObjectNode stats = data.putObject("stats");
            stats.put("hp", 100);
            stats.put("stability", 100);
        }
        if (newFormat) {
            overrideWriter.writeNewFormatFiles(readDir, writeDir, playerId, name, persona, data, oldName, card, roleChanged);
        } else {
            Files.writeString(writeDir.resolve("card.json"), om.writerWithDefaultPrettyPrinter().writeValueAsString(card) + "\n", StandardCharsets.UTF_8);
            Files.writeString(writeDir.resolve("persona.md"), persona, StandardCharsets.UTF_8);
        }

        // ---- 运行时文件：persona / examples / secrets 与 TextBlock（静态目录不改）----
        overrideWriter.upsertTextBlock(playerId, "persona", persona, false);
        overrideWriter.updateNameInDoc(readDir, writeDir, "examples", oldName, name);
        overrideWriter.updateNameInDoc(readDir, writeDir, "secrets", oldName, name);

        // ---- 数据库：Actor ----
        Map<String, Object> newData;
        if (newFormat) {
            // 新格式：以现有 Actor.data 为底（保留 relations/impressions/initialRelations 等引擎数据），只替换角色卡可见字段
            newData = new LinkedHashMap<>(existing);
            for (String key : List.of("role", "gender", "age", "appearance", "abilities", "items", "motives", "constraints",
                    "cover", "aliases", "known", "stats")) {
                if (data.has(key)) newData.put(key, om.convertValue(data.get(key), Object.class));
                else newData.remove(key);
            }
            ObjectNode pub = (ObjectNode) om.readTree(writeDir.resolve("public.json").toFile());
            ObjectNode sec = (ObjectNode) om.readTree(writeDir.resolve("secret.json").toFile());
            Map<String, Object> pubInfo = om.convertValue(pub.path("data"), om.getTypeFactory().constructMapType(LinkedHashMap.class, String.class, Object.class));
            pubInfo.put("publicName", pub.path("publicName").asText(name));
            Map<String, Object> secInfo = om.convertValue(sec.path("data"), om.getTypeFactory().constructMapType(LinkedHashMap.class, String.class, Object.class));
            secInfo.put("trueName", sec.path("trueName").asText(name));
            secInfo.put("trueIdentity", sec.path("trueIdentity").asText(""));
            newData.put("publicName", pub.path("publicName").asText(name));
            newData.put("publicInfo", pubInfo);
            newData.put("secretInfo", secInfo);
            if (!(newData.get("relations") instanceof List<?>)) newData.put("relations", new ArrayList<>());
            if (!(newData.get("initialRelations") instanceof List<?>)) newData.put("initialRelations", new ArrayList<>());
            if (!(newData.get("impressions") instanceof Map<?, ?>)) {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> rels = (List<Map<String, Object>>) newData.get("relations");
                newData.put("impressions", CharacterDataSupport.buildImpressions(playerId, rels, 0));
            }
        } else {
            newData = om.convertValue(data, om.getTypeFactory().constructMapType(LinkedHashMap.class, String.class, Object.class));
        }
        player.setName(name);
        player.setData(newData);
        actorRepo.save(player);

        if (newFormat) {
            String oldCoverName = PlayerCardValidationService.coverField(existing, "name");
            String oldPublicName = oldCoverName.isBlank() ? oldName : oldCoverName.replaceAll("[（(].*$", "").trim();
            String newPublicName = coverName.isBlank() ? name : coverName.replaceAll("[（(].*$", "").trim();
            if (!oldName.equals(name) || !oldPublicName.equals(newPublicName)) {
                overrideWriter.updateOtherCharactersOnPlayerRename(staticCharDir, overrideRoot, playerId, oldName, name,
                        oldPublicName, newPublicName, coverJob);
            }
        }

        // ---- 数据库：主角当前档案 / 随身物品（开局同步到 inventory 与 initialInventory）----
        List<Map<String, Object>> inv = new ArrayList<>();
        for (String item : items) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", item);
            m.put("count", 1);
            inv.add(m);
        }
        st.getData().put("inventory", copyInventory(inv));
        st.getData().put("initialInventory", copyInventory(inv));
        saveRepo.save(st);
        turnSnapshotService.captureCurrentSnapshot();
        log.info("主角卡已更新：{}（{}）", name, playerId);
        return playerCardOptionsService.withMode(viewBuilder.toView(player, false), st);
    }

    // ================= 新增自定义主角（保留原主角为 NPC / 队友） =================

    private Map<String, Object> doSaveNewProtagonist(SaveState st, Map<String, Object> req,
                                                     Map<String, Object> existingSelection) throws Exception {
        boolean editing = existingSelection != null && "new".equals(PlayerCardValidationService.str(existingSelection, "mode", ""));
        String customId;
        String originalId;
        Actor original;
        Actor custom = null;
        if (editing) {
            customId = PlayerCardValidationService.str(existingSelection, "playerId", "");
            originalId = PlayerCardValidationService.str(existingSelection, "originalPlayerId", "");
            custom = actorRepo.findById(customId)
                    .orElseThrow(() -> new IllegalStateException("Custom protagonist character not found: " + customId));
            original = actorRepo.findById(originalId)
                    .orElseThrow(() -> new IllegalStateException("Original protagonist character not found: " + originalId));
            if (!customId.equals(st.getPlayerId())) {
                throw new IllegalStateException("Current protagonist is not the custom character: " + st.getPlayerId());
            }
        } else {
            originalId = st.getPlayerId();
            original = actorRepo.findById(originalId)
                    .orElseThrow(() -> new IllegalStateException("Protagonist character card not found: " + originalId));
            if (original.getControl() != Control.PLAYER) {
                throw new IllegalStateException("The current protagonist is not player-controlled: " + originalId);
            }
            customId = overrideWriter.allocateCustomActorId();
        }
        String keepOriginalAs = PlayerCardValidationService.str(req, "keepOriginalAs",
                editing ? PlayerCardValidationService.str(existingSelection, "keepOriginalAs", "party") : "party").toLowerCase(Locale.ROOT);
        if (!List.of("party", "npc").contains(keepOriginalAs)) {
            throw new IllegalArgumentException("keepOriginalAs must be party or npc");
        }
        String oldCustomName = editing && custom != null ? custom.getName() : "";
        String name = PlayerCardValidationService.str(req, "name", oldCustomName);
        String role = PlayerCardValidationService.str(req, "role", editing && custom != null ? PlayerCardValidationService.str(custom.getData() == null ? Map.of() : custom.getData(), "role", "") : "");
        if (name.isBlank()) throw new IllegalArgumentException("Name is required");
        if (role.isBlank()) throw new IllegalArgumentException("Role/occupation is required");
        if (name.length() > 40) throw new IllegalArgumentException("Name must be at most 40 characters");
        if (role.length() > 200) throw new IllegalArgumentException("Role/occupation must be at most 200 characters");
        validation.ensureNameAvailable(customId, name);

        String publicNameIn = PlayerCardValidationService.limit(PlayerCardValidationService.str(req, "publicName", ""), 100, "Public name");
        String trueName = PlayerCardValidationService.limit(PlayerCardValidationService.str(req, "trueName", name), 40, "True name");
        if (trueName.isBlank()) trueName = name;
        String trueIdentity = PlayerCardValidationService.limit(PlayerCardValidationService.str(req, "trueIdentity", role), 200, "True identity");
        if (trueIdentity.isBlank()) trueIdentity = role;
        String regionId = PlayerCardValidationService.limit(PlayerCardValidationService.str(req, "regionId", ""), 32, "Region");
        if (!regionId.isBlank() && !playerCardOptionsService.regionIds().contains(regionId)) {
            throw new IllegalArgumentException("Unknown region: " + regionId);
        }
        List<String> aliasesInput = PlayerCardValidationService.list(req, "aliases", 12, 80, "Aliases");
        String gender = PlayerCardValidationService.limit(PlayerCardValidationService.str(req, "gender", ""), 20, "Gender");
        String age = PlayerCardValidationService.limit(PlayerCardValidationService.str(req, "age", ""), 20, "Age");
        String appearance = PlayerCardValidationService.limit(PlayerCardValidationService.str(req, "appearance", ""), 600, "Appearance");
        String currentGoal = PlayerCardValidationService.limit(PlayerCardValidationService.str(req, "currentGoal", ""), 500, "Current goal");
        String ultimateGoal = PlayerCardValidationService.limit(PlayerCardValidationService.str(req, "ultimateGoal", ""), 500, "Ultimate goal");
        String arcGoal = PlayerCardValidationService.limit(PlayerCardValidationService.str(req, "arcGoal", ""), 500, "Arc goal");
        double currentWeight = validation.weight(req, "currentWeight", 50, "Current weight");
        double ultimateWeight = validation.weight(req, "ultimateWeight", 100, "Ultimate weight");
        double arcWeight = validation.weight(req, "arcWeight", 90, "Arc weight");
        List<String> abilities = PlayerCardValidationService.list(req, "abilities", 20, 80, "Abilities");
        List<String> constraints = PlayerCardValidationService.list(req, "constraints", 20, 100, "Constraints");
        List<Map<String, Object>> items = validation.parseItems(req);
        Map<String, Object> stats = validation.parseStats(req);
        List<Map<String, Object>> secrets = validation.parseSecrets(req, customId);
        List<Map<String, Object>> beliefs = validation.parseBeliefs(req);
        List<Map<String, Object>> relations = validation.parseRelationSeeds(req, customId);
        String coverName = PlayerCardValidationService.limit(PlayerCardValidationService.str(req, "coverName", ""), 100, "Cover name");
        String coverJob = PlayerCardValidationService.limit(PlayerCardValidationService.str(req, "coverJob", ""), 150, "Cover job");
        String coverLanguage = PlayerCardValidationService.limit(PlayerCardValidationService.str(req, "coverLanguage", ""), 150, "Language/accent");
        List<String> coverDocs = PlayerCardValidationService.list(req, "coverDocuments", 12, 80, "Cover documents");
        String persona = PlayerCardValidationService.str(req, "persona", "");
        if (persona.isBlank()) persona = "# " + name + "\n\n" + role + "\n";
        if (persona.length() > 4000) throw new IllegalArgumentException("Persona/background must be at most 4000 characters");
        String examples = PlayerCardValidationService.limit(PlayerCardValidationService.str(req, "examples", ""), 4000, "Examples");

        Path overrideRoot = runtimePaths.overridesDir();
        Path customDir = PlayerCardOverrideWriter.characterOverrideDir(overrideRoot, customId);
        Files.createDirectories(customDir);

        String coverPublicName = coverName.isBlank() ? name : coverName.replaceAll("[（(].*$", "").trim();
        if (coverPublicName.isBlank()) coverPublicName = name;
        String publicName = publicNameIn.isBlank() ? coverPublicName : publicNameIn;

        ObjectNode pub = om.createObjectNode();
        pub.put("id", customId);
        pub.put("name", name);
        pub.put("publicName", publicName);
        pub.put("kind", "INDIVIDUAL");
        pub.put("control", "PLAYER");
        pub.putArray("templates");
        ObjectNode pd = pub.putObject("data");
        pd.put("role", role);
        if (!regionId.isBlank()) pd.put("regionId", regionId);
        ArrayNode aliases = pd.putArray("aliases");
        LinkedHashSet<String> aliasSet = new LinkedHashSet<>();
        if (!aliasesInput.isEmpty()) aliasSet.addAll(aliasesInput);
        else {
            aliasSet.add(name);
            if (!coverName.isBlank()) {
                aliasSet.add(coverName);
                String base = coverName.replaceAll("[（(].*$", "").trim();
                if (!base.isBlank()) aliasSet.add(base);
            }
        }
        for (String a : aliasSet) aliases.add(a);
        pd.put("known", true);
        if (!gender.isBlank()) pd.put("gender", gender);
        if (!age.isBlank()) pd.put("age", age);
        if (!appearance.isBlank()) pd.put("appearance", appearance);
        ObjectNode cover = pd.putObject("cover");
        cover.put("name", coverName);
        cover.put("job", coverJob);
        cover.put("language", coverLanguage);
        if (!appearance.isBlank()) cover.put("appearance", appearance);
        ArrayNode docs = cover.putArray("documents");
        for (String d : coverDocs) docs.add(d);

        ObjectNode sec = om.createObjectNode();
        sec.put("id", customId);
        sec.put("trueName", trueName);
        sec.put("trueIdentity", trueIdentity);
        ObjectNode sd = sec.putObject("data");
        sd.put("persona", persona);
        sd.put("examples", examples);
        ArrayNode secretsNode = sd.putArray("secrets");
        for (Map<String, Object> secret : secrets) {
            ObjectNode so = secretsNode.addObject();
            so.put("id", String.valueOf(secret.get("id")));
            so.put("text", String.valueOf(secret.get("text")));
            ArrayNode kws = so.putArray("keywords");
            for (Object kw : (List<?>) secret.get("keywords")) kws.add(String.valueOf(kw));
            ArrayNode kb = so.putArray("knownBy");
            for (Object id : (List<?>) secret.get("knownBy")) kb.add(String.valueOf(id));
        }
        ObjectNode statsNode = sd.putObject("stats");
        for (Map.Entry<String, Object> e : stats.entrySet()) {
            statsNode.put(e.getKey(), ((Number) e.getValue()).doubleValue());
        }
        ArrayNode itemArr = sd.putArray("items");
        int idx = 1;
        for (Map<String, Object> item : items) {
            ObjectNode io = itemArr.addObject();
            io.put("id", "i_custom_" + idx++);
            io.put("name", String.valueOf(item.get("name")));
            if (item.get("count") instanceof Number n && n.intValue() != 1) io.put("count", n.intValue());
            if (item.get("worldItem") != null && !String.valueOf(item.get("worldItem")).isBlank()) {
                io.put("worldItem", String.valueOf(item.get("worldItem")));
            }
        }
        ArrayNode ab = sd.putArray("abilities");
        for (String a : abilities) ab.add(a);
        ObjectNode motives = sd.putObject("motives");
        putMotive(motives, "ultimate", ultimateGoal, ultimateWeight);
        putMotive(motives, "arc", arcGoal, arcWeight);
        putMotive(motives, "current", currentGoal, currentWeight);
        if (motives.isEmpty()) sd.remove("motives");
        ArrayNode cstr = sd.putArray("constraints");
        for (String c : constraints) cstr.add(c);
        sec.set("beliefs", om.valueToTree(beliefs));

        Files.writeString(customDir.resolve("public.json"), om.writerWithDefaultPrettyPrinter().writeValueAsString(pub) + "\n", StandardCharsets.UTF_8);
        Files.writeString(customDir.resolve("secret.json"), om.writerWithDefaultPrettyPrinter().writeValueAsString(sec) + "\n", StandardCharsets.UTF_8);
        StringBuilder relText = new StringBuilder();
        for (Map<String, Object> r : relations) relText.append(om.writeValueAsString(r)).append("\n");
        Files.writeString(customDir.resolve("relations.jsonl"), relText.toString(), StandardCharsets.UTF_8);

        Map<String, Object> pubData = om.convertValue(pd, om.getTypeFactory().constructMapType(LinkedHashMap.class, String.class, Object.class));
        Map<String, Object> secData = om.convertValue(sd, om.getTypeFactory().constructMapType(LinkedHashMap.class, String.class, Object.class));
        Map<String, Object> newData = custom != null && custom.getData() != null
                ? new LinkedHashMap<>(custom.getData()) : new LinkedHashMap<>();
        for (String key : List.of("publicInfo", "secretInfo", "publicName",
                "role", "regionId", "aliases", "cover", "known", "gender", "age", "appearance",
                "stats", "items", "abilities", "motives", "constraints", "agenda")) {
            newData.remove(key);
        }
        Map<String, Object> publicInfo = new LinkedHashMap<>(pubData);
        publicInfo.put("publicName", publicName);
        Map<String, Object> secretInfo = new LinkedHashMap<>(secData);
        secretInfo.put("trueName", trueName);
        secretInfo.put("trueIdentity", trueIdentity);
        newData.put("publicInfo", publicInfo);
        newData.put("secretInfo", secretInfo);
        newData.put("publicName", publicName);
        newData.put("trueName", trueName);
        newData.put("trueIdentity", trueIdentity);
        for (String key : List.of("role", "regionId", "aliases", "cover", "known", "gender", "age", "appearance")) {
            if (pubData.containsKey(key)) newData.put(key, pubData.get(key));
        }
        for (String key : List.of("stats", "items", "abilities", "motives", "constraints")) {
            if (secData.containsKey(key)) newData.put(key, secData.get(key));
        }
        newData.put("relations", CharacterDataSupport.deepCopyList(om, relations));
        newData.put("initialRelations", CharacterDataSupport.deepCopyList(om, relations));
        newData.put("impressions", CharacterDataSupport.buildImpressions(customId, relations, 0));

        if (custom == null) {
            custom = Actor.builder().id(customId).kind(ActorKind.INDIVIDUAL).control(Control.PLAYER)
                    .templates(new ArrayList<>()).data(newData).build();
        }
        custom.setName(name);
        custom.setKind(ActorKind.INDIVIDUAL);
        custom.setControl(Control.PLAYER);
        if (custom.getTemplates() == null) custom.setTemplates(new ArrayList<>());
        custom.setData(newData);
        actorRepo.save(custom);
        overrideWriter.upsertOrDeleteTextBlock(customId, "persona", persona, false);
        overrideWriter.upsertOrDeleteTextBlock(customId, "examples", examples, false);
        overrideWriter.upsertOrDeleteTextBlock(customId, "secrets", joinedSecrets(secrets), true);
        saveBeliefs(customId, beliefs);

        if (!editing) {
            Path originalOverrideDir = PlayerCardOverrideWriter.characterOverrideDir(overrideRoot, originalId);
            boolean originalOverrideExisted = Files.exists(originalOverrideDir.resolve("public.json"))
                    && Files.exists(originalOverrideDir.resolve("secret.json"));
            Map<String, Object> marker = new LinkedHashMap<>();
            marker.put("mode", "new");
            marker.put("playerId", customId);
            marker.put("originalPlayerId", originalId);
            marker.put("keepOriginalAs", keepOriginalAs);
            marker.put("originalOverrideExisted", originalOverrideExisted);
            marker.put("originalParty", copyStringList(st.getData().get("party")));
            marker.put("originalInventory", copyMapList(st.getData().get("inventory")));
            marker.put("originalInitialInventory", copyMapList(st.getData().get("initialInventory")));
            playerCardOverrideService.writePlayerSelection(marker);
            overrideWriter.convertOriginalToAi(original, originalId, overrideRoot);
        } else {
            Map<String, Object> marker = playerCardOverrideService.readPlayerSelection();
            if (marker == null) marker = new LinkedHashMap<>();
            marker.put("keepOriginalAs", keepOriginalAs);
            playerCardOverrideService.writePlayerSelection(marker);
            if (original.getControl() != Control.AI) {
                original.setControl(Control.AI);
                actorRepo.save(original);
            }
        }

        st.setPlayerId(customId);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("mode", "new");
        meta.put("actorId", customId);
        meta.put("originalPlayerId", originalId);
        meta.put("originalName", original.getName());
        meta.put("keepOriginalAs", keepOriginalAs);
        st.getData().put("customPlayer", meta);
        List<String> party = copyStringList(st.getData().get("party"));
        party.remove(customId);
        if ("party".equals(keepOriginalAs)) {
            if (!party.contains(originalId)) party.add(originalId);
        } else {
            party.remove(originalId);
        }
        st.getData().put("party", party);
        List<Map<String, Object>> inv = new ArrayList<>();
        for (Map<String, Object> item : items) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", String.valueOf(item.get("name")));
            m.put("count", item.get("count") instanceof Number n ? Math.max(1, n.intValue()) : 1);
            inv.add(m);
        }
        st.getData().put("inventory", copyInventory(inv));
        st.getData().put("initialInventory", copyInventory(inv));
        saveRepo.save(st);
        turnSnapshotService.captureCurrentSnapshot();
        log.info("{}新增自定义主角：{}（{}）；原主角 {}（{}）保留为{}", editing ? "已更新" : "已",
                name, customId, original.getName(), originalId, "party".equals(keepOriginalAs) ? "队友" : "NPC");
        return playerCardOptionsService.withMode(viewBuilder.toView(custom, true), st);
    }

    private void putMotive(ObjectNode motives, String key, String text, double weight) {
        if (text == null || text.isBlank()) return;
        ObjectNode node = motives.putObject(key);
        node.put("text", text);
        node.put("weight", weight);
    }

    private void saveBeliefs(String holderId, List<Map<String, Object>> beliefs) {
        for (Belief old : beliefRepo.findByHolderId(holderId)) beliefRepo.delete(old);
        for (Map<String, Object> b : beliefs) {
            beliefRepo.save(Belief.builder().id(idGen.next("b")).holderId(holderId)
                    .text(String.valueOf(b.get("text")))
                    .layer(BeliefLayer.valueOf(String.valueOf(b.get("layer"))))
                    .certainty(((Number) b.get("certainty")).doubleValue())
                    .truthValue(TruthValue.valueOf(String.valueOf(b.get("truthValue"))))
                    .source(String.valueOf(b.get("source")))
                    .falsifiable(Boolean.TRUE.equals(b.get("falsifiable")))
                    .build());
        }
    }

    private static String joinedSecrets(List<Map<String, Object>> secrets) {
        StringBuilder sb = new StringBuilder();
        for (Map<String, Object> s : secrets) sb.append("- ").append(s.get("text")).append("\n");
        return sb.toString();
    }

    private Map<String, Object> doRestoreOriginal(SaveState st) throws Exception {
        Map<String, Object> sel = playerCardOverrideService.readPlayerSelection();
        if (sel == null || !"new".equals(PlayerCardValidationService.str(sel, "mode", ""))) return getCard();
        String customId = PlayerCardValidationService.str(sel, "playerId", "");
        String originalId = PlayerCardValidationService.str(sel, "originalPlayerId", "");
        Actor original = actorRepo.findById(originalId)
                .orElseThrow(() -> new IllegalStateException("Original protagonist character not found: " + originalId));
        Path overrideRoot = runtimePaths.overridesDir();
        boolean originalOverrideExisted = Boolean.TRUE.equals(sel.get("originalOverrideExisted"))
                || "true".equalsIgnoreCase(String.valueOf(sel.get("originalOverrideExisted")));
        if (originalOverrideExisted) {
            Path pubFile = PlayerCardOverrideWriter.characterOverrideDir(overrideRoot, originalId).resolve("public.json");
            if (Files.isRegularFile(pubFile)) {
                ObjectNode pub = (ObjectNode) om.readTree(pubFile.toFile());
                pub.put("control", "PLAYER");
                Files.writeString(pubFile, om.writerWithDefaultPrettyPrinter().writeValueAsString(pub) + "\n", StandardCharsets.UTF_8);
            }
        }
        if (!originalOverrideExisted) {
            overrideWriter.deleteTree(PlayerCardOverrideWriter.characterOverrideDir(overrideRoot, originalId));
        }
        original.setControl(Control.PLAYER);
        actorRepo.save(original);

        if (!customId.isBlank()) {
            for (String field : List.of("persona", "examples", "secrets")) {
                textBlockRepo.findByOwnerIdAndField(customId, field).ifPresent(textBlockRepo::delete);
            }
            for (Belief b : beliefRepo.findByHolderId(customId)) beliefRepo.delete(b);
            actorRepo.findById(customId).ifPresent(actorRepo::delete);
            overrideWriter.deleteTree(PlayerCardOverrideWriter.characterOverrideDir(overrideRoot, customId));
        }
        st.setPlayerId(originalId);
        st.getData().put("party", copyStringList(sel.get("originalParty")));
        List<Map<String, Object>> origInv = copyMapList(sel.get("originalInventory"));
        List<Map<String, Object>> origInitInv = copyMapList(sel.get("originalInitialInventory"));
        if (sel.containsKey("originalInventory") || sel.containsKey("originalInitialInventory")) {
            st.getData().put("inventory", copyInventory(origInv));
            st.getData().put("initialInventory", copyInventory(origInitInv));
        }
        if (st.getData().get("partyStatus") instanceof Map<?, ?> ps) {
            Map<String, Object> cleaned = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : ps.entrySet()) {
                if (e.getKey() != null && !customId.equals(String.valueOf(e.getKey()))) {
                    cleaned.put(String.valueOf(e.getKey()), e.getValue());
                }
            }
            st.getData().put("partyStatus", cleaned);
        }
        if (st.getData().get("actorLocations") instanceof Map<?, ?> al && al.containsKey(customId)) {
            Map<String, Object> cleaned = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : al.entrySet()) {
                if (e.getKey() != null && !customId.equals(String.valueOf(e.getKey()))) {
                    cleaned.put(String.valueOf(e.getKey()), e.getValue());
                }
            }
            st.getData().put("actorLocations", cleaned);
        }
        st.getData().remove("customPlayer");
        playerCardOverrideService.clearPlayerSelection();
        saveRepo.save(st);
        turnSnapshotService.captureCurrentSnapshot();
        log.info("已恢复原主角：{}（{}）；移除自定义主角 {}", original.getName(), originalId, customId);
        return playerCardOptionsService.withMode(viewBuilder.toView(original, false), st);
    }

    private static List<String> copyStringList(Object raw) {
        List<String> out = new ArrayList<>();
        if (raw instanceof List<?> l) for (Object o : l) if (o != null) out.add(String.valueOf(o));
        return out;
    }

    private static List<Map<String, Object>> copyMapList(Object raw) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (raw instanceof List<?> l) {
            for (Object o : l) {
                if (!(o instanceof Map<?, ?> m)) continue;
                Map<String, Object> row = new LinkedHashMap<>();
                for (Map.Entry<?, ?> e : m.entrySet()) {
                    if (e.getKey() != null) row.put(String.valueOf(e.getKey()), e.getValue());
                }
                out.add(row);
            }
        }
        return out;
    }

    private static List<Map<String, Object>> copyInventory(List<Map<String, Object>> inv) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> m : inv) out.add(new LinkedHashMap<>(m));
        return out;
    }
}
