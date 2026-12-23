package com.wanxiang.engine.service.player;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.entity.Actor;
import com.wanxiang.engine.entity.Control;
import com.wanxiang.engine.entity.OwnerType;
import com.wanxiang.engine.entity.TextBlock;
import com.wanxiang.engine.repo.ActorRepo;
import com.wanxiang.engine.repo.TextBlockRepo;
import com.wanxiang.engine.service.IdGen;
import com.wanxiang.engine.service.character.CharacterDataSupport;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** 主角卡 runtime overrides 文件写入：新格式卡、改名同步、原主角转 AI 覆盖与运行时角色目录。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PlayerCardOverrideWriter {

    private static final Pattern SAFE_ACTOR_ID = Pattern.compile("^[A-Za-z0-9_-]{1,16}$");

    /** 所有运行时 override 角色目录的唯一解析入口：ID 白名单 + normalize 后必须仍在 characters 根下。 */
    static Path characterOverrideDir(Path overrideRoot, String actorId) {
        if (actorId == null || !SAFE_ACTOR_ID.matcher(actorId).matches()) {
            throw new IllegalArgumentException("Invalid character id for runtime override: " + actorId);
        }
        Path base = overrideRoot.resolve("characters").toAbsolutePath().normalize();
        Path dir = base.resolve(actorId).normalize();
        if (!dir.startsWith(base) || dir.equals(base)) {
            throw new IllegalArgumentException("Character override path escapes override root: " + actorId);
        }
        return dir;
    }

    private final ObjectMapper om;
    private final ScenarioRuntimePaths runtimePaths;
    private final ActorRepo actorRepo;
    private final TextBlockRepo textBlockRepo;
    private final IdGen idGen;

    void deleteTree(Path path) {
        if (path == null || !Files.exists(path)) return;
        try (Stream<Path> walk = Files.walk(path)) {
            for (Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
        } catch (Exception e) {
            log.warn("删除运行时覆盖目录失败（{}）：{}", path, e.getMessage());
        }
    }

    void convertOriginalToAi(Actor original, String originalId, Path overrideRoot) throws Exception {
        Path staticDir = findCharacterDir(originalId);
        Path ovDir = characterOverrideDir(overrideRoot, originalId);
        Files.createDirectories(ovDir);
        Path staticPub = staticDir.resolve("public.json");
        Path staticSec = staticDir.resolve("secret.json");
        if (Files.isRegularFile(staticPub) && Files.isRegularFile(staticSec)) {
            Path ovPub = ovDir.resolve("public.json");
            Path ovSec = ovDir.resolve("secret.json");
            Path srcPub = Files.isRegularFile(ovPub) ? ovPub : staticPub;
            Path srcSec = Files.isRegularFile(ovSec) ? ovSec : staticSec;
            ObjectNode pub = (ObjectNode) om.readTree(srcPub.toFile());
            ObjectNode sec = (ObjectNode) om.readTree(srcSec.toFile());
            pub.put("control", "AI");
            Map<String, Object> fallbackAgenda = ensureAiReadyAgenda(original, sec);
            if (fallbackAgenda != null) {
                Map<String, Object> data = original.getData() == null ? new LinkedHashMap<>() : new LinkedHashMap<>(original.getData());
                data.put("agenda", fallbackAgenda);
                original.setData(data);
            }
            Files.writeString(ovPub, om.writerWithDefaultPrettyPrinter().writeValueAsString(pub) + "\n", StandardCharsets.UTF_8);
            Files.writeString(ovSec, om.writerWithDefaultPrettyPrinter().writeValueAsString(sec) + "\n", StandardCharsets.UTF_8);
        } else {
            Path staticCard = staticDir.resolve("card.json");
            if (Files.isRegularFile(staticCard)) {
                ObjectNode card = (ObjectNode) om.readTree(staticCard.toFile());
                card.put("control", "AI");
                Files.writeString(ovDir.resolve("card.json"), om.writerWithDefaultPrettyPrinter().writeValueAsString(card) + "\n", StandardCharsets.UTF_8);
                for (String field : List.of("persona", "examples", "secrets")) {
                    Path md = staticDir.resolve(field + ".md");
                    if (Files.isRegularFile(md)) Files.copy(md, ovDir.resolve(field + ".md"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        original.setControl(Control.AI);
        actorRepo.save(original);
    }

    /** 旧剧本预设主角转为 AI 时，如缺少 agenda 则用其已有动机派生一个保守的幕后议程 */
    private Map<String, Object> ensureAiReadyAgenda(Actor original, ObjectNode sec) {
        ObjectNode data = sec.path("data").isObject() ? (ObjectNode) sec.get("data") : sec.putObject("data");
        ObjectNode agenda = data.path("agenda").isObject() ? (ObjectNode) data.get("agenda") : null;
        boolean hasSteps = agenda != null && agenda.path("steps").isArray() && !agenda.path("steps").isEmpty();
        if (hasSteps) return null;
        Map<?, ?> actorData = original.getData() == null ? Map.of() : original.getData();
        Map<?, ?> motives = actorData.get("motives") instanceof Map<?, ?> mm ? mm : Map.of();
        List<String> steps = new ArrayList<>();
        for (String key : List.of("current", "arc", "ultimate")) {
            Object m = motives.get(key);
            if (m instanceof Map<?, ?> mm) {
                Object text = mm.get("text");
                if (text != null && !String.valueOf(text).isBlank() && !steps.contains(String.valueOf(text).trim())) {
                    steps.add(String.valueOf(text).trim());
                }
            }
        }
        if (steps.isEmpty()) return null;
        ObjectNode newAgenda = data.putObject("agenda");
        newAgenda.put("title", steps.get(0).length() > 64 ? steps.get(0).substring(0, 64) : steps.get(0));
        newAgenda.put("hoursPerStep", 2);
        ArrayNode arr = newAgenda.putArray("steps");
        for (String step : steps) arr.add(step);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("title", newAgenda.path("title").asText());
        out.put("hoursPerStep", 2);
        out.put("steps", new ArrayList<>(steps));
        return out;
    }

    String allocateCustomActorId() {
        Path overrideRoot = runtimePaths.overridesDir();
        for (int i = 0; i < 50; i++) {
            String id = idGen.next("c");
            if (id.length() > 16) continue;
            if (actorRepo.existsById(id)) continue;
            if (Files.exists(characterOverrideDir(overrideRoot, id))) continue;
            return id;
        }
        throw new IllegalStateException("Failed to allocate a custom character id");
    }

    void upsertOrDeleteTextBlock(String actorId, String field, String content, boolean gmOnly) {
        if (content == null || content.isBlank()) {
            textBlockRepo.findByOwnerIdAndField(actorId, field).ifPresent(textBlockRepo::delete);
            return;
        }
        upsertTextBlock(actorId, field, content, gmOnly);
    }

    /** 开局自定义主角：同步更新其他角色对主角的初始称呼/认知日志，只写 runtime overrides + DB，不改静态文件 */
    void updateOtherCharactersOnPlayerRename(Path playerDir, Path overrideRoot, String playerId, String oldName, String newName,
                                                    String oldPublicName, String newPublicName, String newCoverJob) throws Exception {
        Path root = runtimePaths.activeScenarioDir();
        Path chars = root.resolve("characters");
        if (!Files.isDirectory(chars)) return;
        boolean coverChanged = !oldPublicName.equals(newPublicName);
        try (Stream<Path> dirs = Files.list(chars)) {
            for (Path dir : dirs.filter(Files::isDirectory).toList()) {
                if (dir.equals(playerDir)) continue;
                Path pubFile = dir.resolve("public.json");
                Path staticRelFile = dir.resolve("relations.jsonl");
                if (!Files.exists(pubFile) || !Files.exists(staticRelFile)) continue;
                JsonNode pub = om.readTree(pubFile.toFile());
                String actorId = pub.path("id").asText();
                Path overrideRelFile = characterOverrideDir(overrideRoot, actorId).resolve("relations.jsonl");
                Path readRelFile = Files.isRegularFile(overrideRelFile) ? overrideRelFile : staticRelFile;
                List<Map<String, Object>> rels = CharacterDataSupport.parseRelations(om, readRelFile);
                boolean changed = false;
                for (Map<String, Object> r : rels) {
                    if (!playerId.equals(String.valueOf(r.get("subject")))) continue;
                    boolean knowsIdentity = Boolean.TRUE.equals(r.get("knowsIdentity"));
                    if (knowsIdentity && !oldName.equals(newName)) {
                        r.put("knownAs", newName);
                        changed = true;
                    } else if (!knowsIdentity && coverChanged) {
                        r.put("knownAs", newCoverJob == null || newCoverJob.isBlank()
                                ? newPublicName : newPublicName + "，" + newCoverJob.trim());
                        changed = true;
                    }
                    if (r.get("text") instanceof String text) {
                        String nt = text;
                        if (!oldName.equals(newName)) nt = nt.replace(oldName, newName);
                        if (coverChanged && !oldPublicName.isBlank()) nt = nt.replace(oldPublicName, newPublicName);
                        if (!nt.equals(text)) { r.put("text", nt); changed = true; }
                    }
                    if (r.get("how") instanceof String how) {
                        String nh = how;
                        if (!oldName.equals(newName)) nh = nh.replace(oldName, newName);
                        if (coverChanged && !oldPublicName.isBlank()) nh = nh.replace(oldPublicName, newPublicName);
                        if (!nh.equals(how)) { r.put("how", nh); changed = true; }
                    }
                }
                if (!changed) continue;
                StringBuilder out = new StringBuilder();
                for (Map<String, Object> r : rels) out.append(om.writeValueAsString(r)).append("\n");
                Files.createDirectories(overrideRelFile.getParent());
                Files.writeString(overrideRelFile, out.toString(), StandardCharsets.UTF_8);

                Actor other = actorRepo.findById(actorId).orElse(null);
                if (other != null) {
                    Map<String, Object> d = other.getData() == null ? new LinkedHashMap<>() : new LinkedHashMap<>(other.getData());
                    List<Map<String, Object>> curRels = d.get("relations") instanceof List<?> l
                            ? CharacterDataSupport.deepCopyList(om, l) : new ArrayList<>();
                    applyPlayerRenameToRelationList(curRels, playerId, oldName, newName, oldPublicName, newPublicName, newCoverJob, coverChanged);
                    d.put("relations", curRels);
                    if (d.get("initialRelations") instanceof List<?> init) {
                        List<Map<String, Object>> initRels = CharacterDataSupport.deepCopyList(om, init);
                        applyPlayerRenameToRelationList(initRels, playerId, oldName, newName, oldPublicName, newPublicName, newCoverJob, coverChanged);
                        d.put("initialRelations", initRels);
                    }
                    d.put("impressions", CharacterDataSupport.buildImpressions(actorId, curRels, 0));
                    other.setData(d);
                    actorRepo.save(other);
                }
            }
        }
    }

    private void applyPlayerRenameToRelationList(List<Map<String, Object>> rels, String playerId, String oldName, String newName,
                                                 String oldPublicName, String newPublicName, String newCoverJob, boolean coverChanged) {
        for (Map<String, Object> r : rels) {
            if (!playerId.equals(String.valueOf(r.get("subject")))) continue;
            boolean knowsIdentity = Boolean.TRUE.equals(r.get("knowsIdentity"));
            if (knowsIdentity && !oldName.equals(newName)) r.put("knownAs", newName);
            else if (!knowsIdentity && coverChanged) {
                r.put("knownAs", newCoverJob == null || newCoverJob.isBlank()
                        ? newPublicName : newPublicName + "，" + newCoverJob.trim());
            }
            if (r.get("text") instanceof String text) {
                String nt = text;
                if (!oldName.equals(newName)) nt = nt.replace(oldName, newName);
                if (coverChanged && !oldPublicName.isBlank()) nt = nt.replace(oldPublicName, newPublicName);
                if (!nt.equals(text)) r.put("text", nt);
            }
            if (r.get("how") instanceof String how) {
                String nh = how;
                if (!oldName.equals(newName)) nh = nh.replace(oldName, newName);
                if (coverChanged && !oldPublicName.isBlank()) nh = nh.replace(oldPublicName, newPublicName);
                if (!nh.equals(how)) r.put("how", nh);
            }
        }
    }

    void updateNameInDoc(Path readDir, Path writeDir, String field, String oldName, String newName) throws Exception {
        if (oldName == null || oldName.isBlank() || oldName.equals(newName)) return;
        String ownerId = cardOwnerIdFromDir(readDir);
        var tbOpt = textBlockRepo.findByOwnerIdAndField(ownerId, field);
        if (tbOpt.isPresent()) {
            TextBlock tb = tbOpt.get();
            String replaced = tb.getContent().replace(oldName, newName);
            tb.setContent(replaced);
            textBlockRepo.save(tb);
        }
        Path writeSecretFile = writeDir.resolve("secret.json");
        // 若前面刚写入运行时覆盖，则在其基础上改，避免被静态旧文件覆盖
        Path readSecretFile = Files.exists(writeSecretFile) ? writeSecretFile : readDir.resolve("secret.json");
        if (Files.exists(readSecretFile)) {
            JsonNode sec = om.readTree(readSecretFile.toFile());
            if (sec instanceof ObjectNode so && so.path("data").isObject()) {
                ObjectNode sd = (ObjectNode) so.get("data");
                for (String key : new String[]{field, "persona".equals(field) ? "persona" : field}) {
                    if (sd.has(key) && sd.get(key).isTextual()) {
                        sd.put(key, sd.get(key).asText().replace(oldName, newName));
                    }
                }
                Files.writeString(writeSecretFile, om.writerWithDefaultPrettyPrinter().writeValueAsString(so) + "\n", StandardCharsets.UTF_8);
            }
            return;
        }
        Path writeMd = writeDir.resolve(field + ".md");
        Path md = Files.exists(writeMd) ? writeMd : readDir.resolve(field + ".md");
        if (Files.exists(md)) {
            String replaced = Files.readString(md, StandardCharsets.UTF_8).replace(oldName, newName);
            Files.writeString(writeMd, replaced, StandardCharsets.UTF_8);
        }
    }

    void writeNewFormatFiles(Path readDir, Path writeDir, String playerId, String name, String persona,
                                     ObjectNode data, String oldName, ObjectNode card, boolean roleChanged) throws Exception {
        Path pubFile = readDir.resolve("public.json");
        Path secFile = readDir.resolve("secret.json");
        ObjectNode pub = (ObjectNode) om.readTree(pubFile.toFile());
        ObjectNode sec = (ObjectNode) om.readTree(secFile.toFile());

        String coverName = data.path("cover").path("name").asText("");
        String publicName = coverName.isBlank() ? name : coverName.replaceAll("[（(].*$", "").trim();
        pub.put("id", playerId);
        pub.put("name", name);
        pub.put("publicName", publicName.isBlank() ? name : publicName);
        ObjectNode pd = pub.path("data").isObject() ? (ObjectNode) pub.get("data") : pub.putObject("data");
        for (String key : new String[]{"role", "aliases", "cover", "known", "gender", "age", "appearance"}) {
            if (data.has(key)) pd.set(key, data.get(key).deepCopy());
            else pd.remove(key);
        }

        sec.put("id", playerId);
        sec.put("trueName", name);
        if (roleChanged || !sec.hasNonNull("trueIdentity") || sec.path("trueIdentity").asText("").isBlank()) {
            sec.put("trueIdentity", data.path("role").asText(""));
        }
        ObjectNode sd = sec.path("data").isObject() ? (ObjectNode) sec.get("data") : sec.putObject("data");
        for (String key : new String[]{"stats", "items", "abilities", "motives", "constraints"}) {
            if (data.has(key)) sd.set(key, data.get(key).deepCopy());
        }
        sd.put("persona", persona);
        if (sd.has("examples") && sd.get("examples").isTextual() && oldName != null && !oldName.isBlank() && !oldName.equals(name)) {
            sd.put("examples", sd.get("examples").asText().replace(oldName, name));
        }
        String secretsJoined = "";
        if (sd.path("secrets").isArray()) {
            StringBuilder sb = new StringBuilder();
            for (JsonNode x : sd.path("secrets")) {
                if (x.path("text").isTextual()) sb.append("- ").append(x.path("text").asText()).append("\n");
            }
            secretsJoined = sb.toString();
        }
        Files.writeString(writeDir.resolve("public.json"), om.writerWithDefaultPrettyPrinter().writeValueAsString(pub) + "\n", StandardCharsets.UTF_8);
        Files.writeString(writeDir.resolve("secret.json"), om.writerWithDefaultPrettyPrinter().writeValueAsString(sec) + "\n", StandardCharsets.UTF_8);
        if (!secretsJoined.isBlank()) upsertTextBlock(playerId, "secrets", secretsJoined, true);
    }

    private String cardOwnerIdFromDir(Path charDir) throws Exception {
        Path pub = charDir.resolve("public.json");
        if (Files.exists(pub)) return om.readTree(pub.toFile()).path("id").asText("");
        Path card = charDir.resolve("card.json");
        if (Files.exists(card)) return om.readTree(card.toFile()).path("id").asText("");
        return "";
    }

    void upsertTextBlock(String playerId, String field, String content, boolean gmOnly) {
        TextBlock tb = textBlockRepo.findByOwnerIdAndField(playerId, field).orElseGet(() ->
                TextBlock.builder().id(idGen.next("tb")).ownerType(OwnerType.ACTOR)
                        .ownerId(playerId).field(field).gmOnly(gmOnly).build());
        tb.setContent(content);
        textBlockRepo.save(tb);
    }

    Path findCharacterDir(String playerId) throws Exception {
        Path root = runtimePaths.activeScenarioDir();
        Path chars = root.resolve("characters");
        if (!Files.isDirectory(chars)) throw new IllegalStateException("Scenario is missing the characters directory");
        try (Stream<Path> dirs = Files.list(chars)) {
            for (Path d : dirs.filter(Files::isDirectory).toList()) {
                for (String fn : new String[]{"public.json", "card.json"}) {
                    Path f = d.resolve(fn);
                    if (!Files.exists(f)) continue;
                    JsonNode j = om.readTree(f.toFile());
                    if (playerId.equals(j.path("id").asText())) return d;
                }
            }
        }
        throw new IllegalStateException("Protagonist character card file not found: " + playerId);
    }

}
