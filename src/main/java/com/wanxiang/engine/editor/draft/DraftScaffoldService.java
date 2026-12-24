package com.wanxiang.engine.editor.draft;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.i18n.ResourceMessages;
import com.wanxiang.engine.service.LocalLogService;
import com.wanxiang.engine.service.store.FileStore;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** 草稿脚手架生成：快速新建结构化实体与世界内嵌地区/派系拆分。 */
final class DraftScaffoldService {

    private final DraftService draftService;
    private final ObjectMapper om;
    private final LocalLogService localLog;
    private final FileStore fileStore;

    DraftScaffoldService(DraftService draftService, ObjectMapper om, LocalLogService localLog) {
        this.draftService = draftService;
        this.om = om;
        this.localLog = localLog;
        this.fileStore = draftService.fileStore();
    }

    /**
     * 手动快速新建结构化实体（地区/派系/角色/支线），一次写入相关文件并只产生一个修订：
     * kind=region/faction -> 写入拆分文件 world/regions/<id>.json 或 world/factions/<id>.json，并更新 world/world.json 的 docs 映射与说明文档；
     * kind=character -> 创建 characters/<id>/{public.json,secret.json,relations.jsonl}；
     * kind=arc -> 创建 arcs/<id>/arc.json + cause.md/truth.md（MAIN 可选择设为起始支线）。
     */
    Map<String, Object> scaffold(String draftId, Map<String, Object> req) throws Exception {
        Map<String, Object> body = req == null ? Map.of() : req;
        String kind = DraftService.str(body, "kind", "").trim().toLowerCase(Locale.ROOT);
        if (!List.of("region", "faction", "character", "arc", "item", "template", "prompt").contains(kind)) {
            throw new IllegalArgumentException("Unsupported scaffold kind (expected region/faction/character/arc/item/template/prompt): " + kind);
        }
        synchronized (draftService.lockFor(draftId)) {
            DraftMeta meta = draftService.readMeta(draftId);
            Path dir = draftService.draftDir(draftId);
            if (!fileStore.isRegularFile(dir.resolve("scenario.json"))) throw new IllegalArgumentException("Draft is missing scenario.json");
            String language = meta.getLanguage();
            JsonNode manifestNode = readJsonObjectStrict(dir.resolve("scenario.json"), "scenario.json");
            ObjectNode manifest = (ObjectNode) manifestNode;
            String name = DraftService.str(body, "name", "").trim();
            if (name.isEmpty()) throw new IllegalArgumentException("name is required");
            if (name.length() > 64) throw new IllegalArgumentException("name must be at most 64 characters");
            String description = DraftService.str(body, "description", "").trim();
            if (description.length() > 20000) throw new IllegalArgumentException("description is too long");

            Set<String> usedActorIds = collectActorIds(dir, manifest);
            String id = DraftService.str(body, "id", "").trim();
            if (kind.equals("item")) {
                Set<String> itemKeys = collectItemKeys(dir);
                if (id.isEmpty()) {
                    id = generateEntityId("it", itemKeys);
                } else {
                    if (!id.matches("^[A-Za-z0-9_]{1,14}$")) {
                        throw new IllegalArgumentException("Item key must be 1-14 characters of letters, digits or underscore: " + id);
                    }
                    if (itemKeys.contains(id)) throw new IllegalArgumentException("Item key already exists in docs.items: " + id);
                }
            } else if (kind.equals("template")) {
                Set<String> used = collectTemplateIds(dir);
                if (id.isEmpty()) {
                    id = generateEntityId("t", used);
                } else {
                    if (!id.matches("^[A-Za-z0-9_]{1,16}$")) {
                        throw new IllegalArgumentException("Template ID must be 1-16 characters of letters, digits or underscore: " + id);
                    }
                    if (used.contains(id)) throw new IllegalArgumentException("Template ID already exists in this draft: " + id);
                }
            } else if (kind.equals("prompt")) {
                Set<String> used = collectPromptNames(dir);
                if (id.isEmpty()) {
                    id = generateEntityId("p", used);
                } else {
                    if (!id.matches("^[A-Za-z0-9_-]{1,40}$")) {
                        throw new IllegalArgumentException("Prompt file name must be 1-40 characters of letters, digits, underscore or hyphen: " + id);
                    }
                    if (used.contains(id)) throw new IllegalArgumentException("Prompt file already exists in this draft: prompts/" + id + ".txt");
                }
            } else if (id.isEmpty()) {
                id = generateEntityId(kind.equals("character") ? "c" : kind.equals("region") ? "r" : kind.equals("faction") ? "f" : "a", usedActorIds);
            } else {
                if (!id.matches("^[A-Za-z0-9_]{1,16}$")) {
                    throw new IllegalArgumentException("ID must be 1-16 characters of letters, digits or underscore: " + id);
                }
                if (usedActorIds.contains(id)) throw new IllegalArgumentException("ID already exists in this draft: " + id);
            }

            Map<String, String> files = new LinkedHashMap<>();
            String openFile;
            if (kind.equals("region") || kind.equals("faction")) {
                JsonNode worldNode = readJsonObjectStrict(dir.resolve("world/world.json"), "world/world.json");
                ObjectNode world = (ObjectNode) worldNode;
                String listKey = kind.equals("region") ? "regions" : "factions";
                String parentId = "";
                String currency = "";
                if (kind.equals("region")) {
                    currency = DraftService.str(body, "currency", "").trim();
                    if (currency.length() > 30) throw new IllegalArgumentException("currency must be at most 30 characters");
                    parentId = DraftService.str(body, "parentId", "").trim();
                    if (!parentId.isEmpty()) {
                        if (parentId.equals(id)) throw new IllegalArgumentException("Region cannot be its own parent: " + id);
                        Set<String> regionIds = new LinkedHashSet<>();
                        for (JsonNode rn : world.path("regions")) {
                            String rid = rn.path("id").asText("");
                            if (!rid.isBlank()) regionIds.add(rid);
                        }
                        Path splitRegions = dir.resolve("world/regions");
                        if (fileStore.isDirectory(splitRegions)) {
                            for (Path f : fileStore.list(splitRegions)) {
                                if (!fileStore.isRegularFile(f) || !f.getFileName().toString().endsWith(".json")) continue;
                                try {
                                    String rid = om.readTree(fileStore.readString(f)).path("id").asText("");
                                    if (!rid.isBlank()) regionIds.add(rid);
                                } catch (Exception ignored) { }
                            }
                        }
                        if (!regionIds.contains(parentId)) throw new IllegalArgumentException("Parent region does not exist: " + parentId);
                    }
                }
                ObjectNode item = om.createObjectNode();
                item.put("id", id);
                item.put("name", name);
                if (!parentId.isEmpty()) item.put("parentId", parentId);
                if (!currency.isEmpty()) item.put("currency", currency);
                List<String> commonKnowledge = parseTextLines(body.get("commonKnowledge"), 30, 300);
                ArrayNode ckArr = item.putArray("commonKnowledge");
                for (String line : commonKnowledge) ckArr.add(line);
                String docsKey = kind.equals("region") ? "regions" : "factions";
                String entityRel = "world/" + docsKey + "/" + id + ".json";
                String docRel = "world/" + docsKey + "/" + id + ".md";
                if (fileStore.exists(dir.resolve(entityRel))) {
                    throw new IllegalArgumentException("File already exists in this draft: " + entityRel);
                }
                ObjectNode docs = world.path("docs").isObject() ? (ObjectNode) world.get("docs") : world.putObject("docs");
                if (!docs.path(docsKey).isObject()) docs.putObject(docsKey);
                ((ObjectNode) docs.get(docsKey)).put(id, docRel);
                if (!docs.hasNonNull("world") || docs.path("world").asText("").isBlank()) {
                    docs.put("world", "world/overview.md");
                }
                // 确保主文件仍保留数组（可为空），实体本身拆到 world/regions/<id>.json 或 world/factions/<id>.json
                ensureArray(world, listKey);
                if (!fileStore.isRegularFile(dir.resolve("world/overview.md"))) {
                    files.put("world/overview.md", ResourceMessages.get("editor", language, "scaffold.world_overview"));
                }
                files.put("world/world.json", om.writerWithDefaultPrettyPrinter().writeValueAsString(world) + "\n");
                files.put(entityRel, om.writerWithDefaultPrettyPrinter().writeValueAsString(item) + "\n");
                String templateKey = kind.equals("region") ? "scaffold.region_doc" : "scaffold.faction_doc";
                String docDescription = description.isEmpty()
                        ? ResourceMessages.get("editor", language, "scaffold.region_default_description") : description;
                StringBuilder docText = new StringBuilder(ResourceMessages.format("editor", language, templateKey,
                        Map.of("name", name, "description", docDescription)));
                if (!commonKnowledge.isEmpty()) {
                    StringBuilder items = new StringBuilder();
                    for (String line : commonKnowledge) items.append("- ").append(line).append("\n");
                    docText.append(ResourceMessages.format("editor", language, "scaffold.common_knowledge_block",
                            Map.of("items", items.toString())));
                }
                files.put(docRel, docText.toString());
                openFile = entityRel;
            } else if (kind.equals("item")) {
                ObjectNode world = (ObjectNode) readJsonObjectStrict(dir.resolve("world/world.json"), "world/world.json");
                String docRel = "world/items/" + id + ".md";
                if (fileStore.exists(dir.resolve(docRel))) {
                    throw new IllegalArgumentException("File already exists in this draft: " + docRel);
                }
                ObjectNode docs = world.path("docs").isObject() ? (ObjectNode) world.get("docs") : world.putObject("docs");
                if (!docs.path("items").isObject()) docs.putObject("items");
                ObjectNode itemMap = (ObjectNode) docs.get("items");
                if (itemMap.has(id)) throw new IllegalArgumentException("Item key already exists in docs.items: " + id);
                itemMap.put(id, docRel);
                if (!docs.hasNonNull("world") || docs.path("world").asText("").isBlank()) {
                    docs.put("world", "world/overview.md");
                }
                if (!fileStore.isRegularFile(dir.resolve("world/overview.md"))) {
                    files.put("world/overview.md", ResourceMessages.get("editor", language, "scaffold.world_overview"));
                }
                files.put("world/world.json", om.writerWithDefaultPrettyPrinter().writeValueAsString(world) + "\n");
                String docDescription = description.isEmpty()
                        ? ResourceMessages.get("editor", language, "scaffold.item_default_description") : description;
                files.put(docRel, ResourceMessages.format("editor", language, "scaffold.item_doc",
                        Map.of("name", name, "description", docDescription)));
                openFile = docRel;
            } else if (kind.equals("template")) {
                String rel = "templates/" + id + ".json";
                if (fileStore.exists(dir.resolve(rel))) throw new IllegalArgumentException("File already exists in this draft: " + rel);
                ObjectNode tpl = om.createObjectNode();
                tpl.put("id", id);
                tpl.put("name", name);
                ObjectNode td = tpl.putObject("data");
                td.put("transientBase", true);
                td.put("description", description);
                td.put("summary", name);
                td.putArray("tags");
                ArrayNode ck = td.putArray("commonKnowledge");
                for (String line : parseTextLines(body.get("commonKnowledge"), 30, 300)) ck.add(line);
                td.putArray("worldview");
                td.putObject("values");
                td.putArray("constraints");
                td.put("speech", "");
                files.put(rel, om.writerWithDefaultPrettyPrinter().writeValueAsString(tpl) + "\n");
                openFile = rel;
            } else if (kind.equals("prompt")) {
                String rel = "prompts/" + id + ".txt";
                if (fileStore.exists(dir.resolve(rel))) throw new IllegalArgumentException("File already exists in this draft: " + rel);
                String content = description.isEmpty()
                        ? ResourceMessages.get("editor", language, "scaffold.prompt_default")
                        : description + "\n";
                files.put(rel, content);
                String stage = DraftService.str(body, "promptStage", "").trim();
                if (!stage.isEmpty()) {
                    if (!List.of("facts", "character_agent", "narrative", "state", "review", "summarize").contains(stage)) {
                        throw new IllegalArgumentException("Unsupported prompt stage: " + stage);
                    }
                    ObjectNode extras = manifest.path("promptExtras").isObject()
                            ? (ObjectNode) manifest.get("promptExtras") : manifest.putObject("promptExtras");
                    extras.put(stage, rel);
                    files.put("scenario.json", om.writerWithDefaultPrettyPrinter().writeValueAsString(manifest) + "\n");
                }
                openFile = rel;
            } else if (kind.equals("character")) {
                String control = DraftService.str(body, "control", "AI").trim().toUpperCase(Locale.ROOT);
                if (!List.of("AI", "PLAYER").contains(control)) control = "AI";
                String role = DraftService.str(body, "role", "").trim();
                if (role.isEmpty()) role = ResourceMessages.get("editor", language, "scaffold.character_default_role");
                boolean known = !body.containsKey("known") || Boolean.parseBoolean(String.valueOf(body.get("known")));
                ObjectNode pub = om.createObjectNode();
                pub.put("id", id);
                pub.put("name", name);
                pub.put("publicName", name);
                pub.put("kind", "INDIVIDUAL");
                pub.put("control", control);
                pub.putArray("templates");
                ObjectNode pd = pub.putObject("data");
                pd.put("role", role);
                String scaffoldRegionId = DraftService.str(body, "regionId", "").trim();
                if (!scaffoldRegionId.isEmpty()) {
                    if (scaffoldRegionId.length() > 16) throw new IllegalArgumentException("regionId must be at most 16 characters");
                    pd.put("regionId", scaffoldRegionId);
                }
                pd.putArray("aliases");
                pd.put("known", known);
                ObjectNode sec = om.createObjectNode();
                sec.put("id", id);
                sec.put("trueName", name);
                sec.put("trueIdentity", role);
                ObjectNode sd = sec.putObject("data");
                sd.put("persona", description);
                sd.put("examples", "");
                List<String> secretLines = parseTextLines(body.get("secrets"), 20, 500);
                ArrayNode secretsArr = sd.putArray("secrets");
                if (!secretLines.isEmpty()) {
                    Set<String> usedSecretIds = collectSecretIds(dir);
                    for (String line : secretLines) {
                        String sid = generateEntityId("s", usedSecretIds);
                        usedSecretIds.add(sid);
                        ObjectNode so = secretsArr.addObject();
                        so.put("id", sid);
                        so.put("text", line);
                        so.putArray("keywords");
                        so.putArray("knownBy").add(id);
                    }
                }
                ObjectNode stats = sd.putObject("stats");
                stats.put("hp", 100);
                stats.put("stability", 100);
                sd.putArray("items");
                sd.putArray("abilities");
                ObjectNode motives = sd.putObject("motives");
                ObjectNode current = motives.putObject("current");
                current.put("text", "");
                current.put("weight", 50);
                sd.putArray("constraints");
                ObjectNode agenda = sd.putObject("agenda");
                agenda.put("title", "");
                agenda.put("hoursPerStep", 1);
                agenda.putArray("steps");
                sec.putArray("beliefs");
                files.put("characters/" + id + "/public.json", om.writerWithDefaultPrettyPrinter().writeValueAsString(pub) + "\n");
                files.put("characters/" + id + "/secret.json", om.writerWithDefaultPrettyPrinter().writeValueAsString(sec) + "\n");
                files.put("characters/" + id + "/relations.jsonl", "");
                openFile = "characters/" + id + "/public.json";
            } else {
                String arcKind = DraftService.str(body, "arcKind", "SIDEQUEST").trim().toUpperCase(Locale.ROOT);
                if (!List.of("MAIN", "SIDEQUEST", "DAILY").contains(arcKind)) arcKind = "SIDEQUEST";
                String nodeId = id + "_n1";
                if (nodeId.length() > 16) {
                    Set<String> existing = new LinkedHashSet<>(usedActorIds);
                    nodeId = generateEntityId("n", existing);
                }
                ObjectNode arc = om.createObjectNode();
                arc.put("id", id);
                arc.put("kind", arcKind);
                arc.put("title", name);
                arc.put("status", "ACTIVE");
                arc.put("windowFromHour", 0);
                arc.put("windowToHour", 48);
                ObjectNode node = arc.putArray("nodes").addObject();
                node.put("id", nodeId);
                node.put("ord", 1);
                node.put("scene", ResourceMessages.get("editor", language, "scaffold.arc_default_scene"));
                ArrayNode opts = node.putArray("options");
                opts.addObject().put("kind", "talk").put("text", ResourceMessages.get("editor", language, "scaffold.arc_option_talk"));
                opts.addObject().put("kind", "investigate").put("text", ResourceMessages.get("editor", language, "scaffold.arc_option_investigate"));
                opts.addObject().put("kind", "push").put("text", ResourceMessages.get("editor", language, "scaffold.arc_option_push"));
                opts.addObject().put("kind", "risk").put("text", ResourceMessages.get("editor", language, "scaffold.arc_option_risk"));
                node.put("goal", ResourceMessages.get("editor", language, "scaffold.arc_goal"));
                node.putArray("advanceAnyFlags").add(arcKind + "_" + nodeId + "_progress");
                node.putArray("advanceOnLocation");
                node.putArray("advanceAnyKeywords");
                arc.putArray("endings");
                arc.putArray("clues");
                arc.putArray("threats");
                files.put("arcs/" + id + "/arc.json", om.writerWithDefaultPrettyPrinter().writeValueAsString(arc) + "\n");
                files.put("arcs/" + id + "/cause.md", description);
                files.put("arcs/" + id + "/truth.md", "");
                boolean setStartArc = Boolean.parseBoolean(String.valueOf(body.getOrDefault("setStartArc", arcKind.equals("MAIN"))));
                if (arcKind.equals("MAIN") && setStartArc) {
                    manifest.put("startArc", id);
                    files.put("scenario.json", om.writerWithDefaultPrettyPrinter().writeValueAsString(manifest) + "\n");
                }
                openFile = "arcs/" + id + "/arc.json";
            }
            Map<String, Object> written = draftService.writeFiles(draftId, files, "scaffold " + kind, "editor");
            localLog.activity("editor", "scaffold", DraftService.ctx("draftId", draftId, "kind", kind, "id", id,
                    "revision", written.get("revision")));
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("kind", kind);
            out.put("id", id);
            out.put("name", name);
            out.put("openFile", openFile);
            out.put("revision", written.get("revision"));
            out.put("files", written.get("files"));
            return out;
        }
    }

    /**
     * 将 world/world.json 中内嵌的 regions/factions 数组拆分为独立文件
     * world/regions/<id>.json、world/factions/<id>.json，并清空主文件中的对应数组；
     * 若对应 .md 文档已存在且 docs 映射缺失则自动补登记；所有变更生成一个修订。
     */
    Map<String, Object> splitWorldEntities(String draftId) throws Exception {
        synchronized (draftService.lockFor(draftId)) {
            draftService.readMeta(draftId);
            Path dir = draftService.draftDir(draftId);
            ObjectNode world = (ObjectNode) readJsonObjectStrict(dir.resolve("world/world.json"), "world/world.json");
            Map<String, String> files = new LinkedHashMap<>();
            List<String> moved = new ArrayList<>();
            Set<String> seenIds = new LinkedHashSet<>();
            for (String kind : List.of("regions", "factions")) {
                JsonNode arrNode = world.get(kind);
                if (arrNode == null || arrNode.isNull()) continue;
                if (!(arrNode instanceof ArrayNode arr)) {
                    throw new IllegalArgumentException("world." + kind + " must be an array");
                }
                if (arr.isEmpty()) continue;
                ObjectNode docs = null;
                for (int i = 0; i < arr.size(); i++) {
                    JsonNode node = arr.get(i);
                    if (!(node instanceof ObjectNode entity)) {
                        throw new IllegalArgumentException("world." + kind + "[" + i + "] must be a JSON object");
                    }
                    String id = entity.path("id").asText("").trim();
                    if (!id.matches("^[A-Za-z0-9_]{1,16}$")) {
                        throw new IllegalArgumentException("Invalid world." + kind + "[" + i + "] id: " + id);
                    }
                    if (!seenIds.add(id)) {
                        throw new IllegalArgumentException("Duplicate actor ID in world.json: " + id);
                    }
                    String rel = "world/" + kind + "/" + id + ".json";
                    if (fileStore.exists(dir.resolve(rel)) || files.containsKey(rel)) {
                        throw new IllegalArgumentException("Split file already exists: " + rel);
                    }
                    files.put(rel, om.writerWithDefaultPrettyPrinter().writeValueAsString(entity) + "\n");
                    moved.add(rel);
                    String docRel = "world/" + kind + "/" + id + ".md";
                    if (fileStore.isRegularFile(dir.resolve(docRel))) {
                        if (docs == null) {
                            docs = world.path("docs").isObject() ? (ObjectNode) world.get("docs") : world.putObject("docs");
                        }
                        if (!docs.path(kind).isObject()) docs.putObject(kind);
                        ObjectNode map = (ObjectNode) docs.get(kind);
                        if (!map.hasNonNull(id) || map.path(id).asText("").isBlank()) map.put(id, docRel);
                    }
                }
                world.putArray(kind);
            }
            if (moved.isEmpty()) {
                Map<String, Object> out = new LinkedHashMap<>();
                out.put("moved", List.of());
                out.put("count", 0);
                return out;
            }
            files.put("world/world.json", om.writerWithDefaultPrettyPrinter().writeValueAsString(world) + "\n");
            Map<String, Object> written = draftService.writeFiles(draftId, files, "split world entities", "editor");
            localLog.activity("editor", "split_world_entities", DraftService.ctx("draftId", draftId, "count", moved.size(),
                    "revision", written.get("revision")));
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("moved", moved);
            out.put("count", moved.size());
            out.put("revision", written.get("revision"));
            out.put("files", written.get("files"));
            out.put("updatedAt", written.get("updatedAt"));
            return out;
        }
    }

    private Set<String> collectItemKeys(Path dir) {
        Set<String> keys = new LinkedHashSet<>();
        try {
            Path worldFile = dir.resolve("world/world.json");
            if (fileStore.isRegularFile(worldFile)) {
                JsonNode items = om.readTree(fileStore.readString(worldFile)).path("docs").path("items");
                items.fieldNames().forEachRemaining(keys::add);
            }
        } catch (Exception ignored) { }
        return keys;
    }

    private Set<String> collectTemplateIds(Path dir) {
        Set<String> ids = new LinkedHashSet<>();
        Path tdir = dir.resolve("templates");
        if (!fileStore.isDirectory(tdir)) return ids;
        try {
            for (Path f : fileStore.list(tdir)) {
                if (!fileStore.isRegularFile(f) || !f.getFileName().toString().endsWith(".json")) continue;
                String fn = f.getFileName().toString();
                ids.add(fn.substring(0, fn.length() - 5));
                try {
                    String tid = om.readTree(fileStore.readString(f)).path("id").asText("");
                    if (!tid.isBlank()) ids.add(tid);
                } catch (Exception ignored) { }
            }
        } catch (Exception ignored) { }
        return ids;
    }

    private Set<String> collectPromptNames(Path dir) {
        Set<String> names = new LinkedHashSet<>();
        Path pdir = dir.resolve("prompts");
        if (!fileStore.isDirectory(pdir)) return names;
        try {
            for (Path f : fileStore.list(pdir)) {
                if (!fileStore.isRegularFile(f) || !f.getFileName().toString().endsWith(".txt")) continue;
                String fn = f.getFileName().toString();
                names.add(fn.substring(0, fn.length() - 4));
            }
        } catch (Exception ignored) { }
        return names;
    }

    private JsonNode readJsonObjectStrict(Path file, String label) throws Exception {
        if (!fileStore.isRegularFile(file)) throw new IllegalArgumentException("Missing " + label);
        try {
            JsonNode node = om.readTree(fileStore.readString(file));
            if (!(node instanceof ObjectNode)) throw new IllegalArgumentException(label + " must be a JSON object");
            return node;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException(label + " is not valid JSON: " + e.getMessage());
        }
    }

    private static ArrayNode ensureArray(ObjectNode parent, String field) {
        JsonNode existing = parent.get(field);
        if (existing instanceof ArrayNode arr) return arr;
        return parent.putArray(field);
    }

    private Set<String> collectActorIds(Path dir, ObjectNode manifest) {
        Set<String> ids = new LinkedHashSet<>();
        try {
            Path worldFile = dir.resolve("world/world.json");
            if (fileStore.isRegularFile(worldFile)) {
                JsonNode world = om.readTree(fileStore.readString(worldFile));
                for (String key : List.of("regions", "factions")) {
                    for (JsonNode n : world.path(key)) {
                        if (n.path("id").asText("").isBlank()) continue;
                        ids.add(n.path("id").asText());
                    }
                }
            }
        } catch (Exception ignored) { }
        for (String sub : List.of("world/regions", "world/factions")) {
            Path splitDir = dir.resolve(sub);
            if (!fileStore.isDirectory(splitDir)) continue;
            try {
                for (Path f : fileStore.list(splitDir)) {
                    if (!fileStore.isRegularFile(f) || !f.getFileName().toString().endsWith(".json")) continue;
                    try {
                        String eid = om.readTree(fileStore.readString(f)).path("id").asText("");
                        if (!eid.isBlank()) ids.add(eid);
                    } catch (Exception ignored) { }
                }
            } catch (Exception ignored) { }
        }
        Path charsDir = dir.resolve("characters");
        if (fileStore.isDirectory(charsDir)) {
            try {
                for (Path d : fileStore.list(charsDir)) {
                    if (!fileStore.isDirectory(d)) continue;
                    ids.add(d.getFileName().toString());
                    for (String fn : List.of("public.json", "card.json")) {
                        Path f = d.resolve(fn);
                        if (!fileStore.isRegularFile(f)) continue;
                        try {
                            String cid = om.readTree(fileStore.readString(f)).path("id").asText("");
                            if (!cid.isBlank()) ids.add(cid);
                        } catch (Exception ignored) { }
                    }
                }
            } catch (Exception ignored) { }
        }
        Path arcsDir = dir.resolve("arcs");
        if (fileStore.isDirectory(arcsDir)) {
            try {
                for (Path d : fileStore.list(arcsDir)) {
                    if (!fileStore.isDirectory(d)) continue;
                    ids.add(d.getFileName().toString());
                    Path af = d.resolve("arc.json");
                    if (!fileStore.isRegularFile(af)) continue;
                    try {
                        JsonNode arcNode = om.readTree(fileStore.readString(af));
                        String aid = arcNode.path("id").asText("");
                        if (!aid.isBlank()) ids.add(aid);
                        for (JsonNode n : arcNode.path("nodes")) {
                            String nid = n.path("id").asText("");
                            if (!nid.isBlank()) ids.add(nid);
                        }
                    } catch (Exception ignored) { }
                }
            } catch (Exception ignored) { }
        }
        if (manifest != null && !manifest.path("playerId").asText("").isBlank()) ids.add(manifest.path("playerId").asText());
        return ids;
    }

    private static List<String> parseTextLines(Object raw, int maxItems, int maxLen) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                if (item == null || out.size() >= maxItems) continue;
                String s = String.valueOf(item).trim();
                if (!s.isEmpty()) out.add(s.length() > maxLen ? s.substring(0, maxLen) : s);
            }
            return out;
        }
        String text = String.valueOf(raw);
        for (String line : text.split("\\r?\\n")) {
            if (out.size() >= maxItems) break;
            String s = line.trim();
            if (s.isEmpty()) continue;
            out.add(s.length() > maxLen ? s.substring(0, maxLen) : s);
        }
        return out;
    }

    private Set<String> collectSecretIds(Path dir) {
        Set<String> ids = new LinkedHashSet<>();
        Path charsDir = dir.resolve("characters");
        if (!fileStore.isDirectory(charsDir)) return ids;
        try {
            for (Path d : fileStore.list(charsDir)) {
                if (!fileStore.isDirectory(d)) continue;
                Path sf = d.resolve("secret.json");
                if (!fileStore.isRegularFile(sf)) continue;
                try {
                    for (JsonNode s : om.readTree(fileStore.readString(sf)).path("data").path("secrets")) {
                        String sid = s.path("id").asText("");
                        if (!sid.isBlank()) ids.add(sid);
                    }
                } catch (Exception ignored) { }
            }
        } catch (Exception ignored) { }
        return ids;
    }

    private static String generateEntityId(String prefix, Set<String> used) {
        String alphabet = "abcdefghjkmnpqrstuvwxyz23456789";
        java.util.Random rnd = new java.util.Random();
        for (int attempt = 0; attempt < 50; attempt++) {
            StringBuilder sb = new StringBuilder(prefix).append('_');
            for (int i = 0; i < 6; i++) sb.append(alphabet.charAt(rnd.nextInt(alphabet.length())));
            String id = sb.toString();
            if (!used.contains(id)) return id;
        }
        return prefix + "_" + Long.toString(System.nanoTime(), 36).replaceAll("[^a-z0-9]", "").substring(0, 6);
    }

}
