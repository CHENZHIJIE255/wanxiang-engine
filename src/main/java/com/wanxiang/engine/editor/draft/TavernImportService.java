package com.wanxiang.engine.editor.draft;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.i18n.ResourceMessages;
import com.wanxiang.engine.service.LocalLogService;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import com.wanxiang.engine.service.store.FileStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.imaging.Imaging;
import org.apache.commons.imaging.common.GenericImageMetadata;
import org.apache.commons.imaging.common.ImageMetadata;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * SillyTavern 数据互操作（自行实现公开格式解析，不复制 SillyTavern AGPL 代码）：
 * - 导入 Character Card V1/V2（JSON 或 PNG 内嵌 chara/ccv3 文本块）为新角色；
 * - 导入 World Info / 角色卡内嵌 character_book 为 world.facts（保留关键词触发）；
 * - 导出当前草稿角色为 Character Card V2、导出世界事实为 World Info JSON。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TavernImportService {

    private static final int MAX_CARD_BYTES = 5 * 1024 * 1024;
    private static final int MAX_FACT_TEXT = 1024;
    private static final int CHUNK_SIZE = 1000;
    private static final String ID_CHARS = "abcdefghijklmnopqrstuvwxyz0123456789";
    private static final byte[] PNG_SIGNATURE = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};

    private final DraftService draftService;
    private final ObjectMapper om;
    private final ScenarioRuntimePaths runtimePaths;
    private final LocalLogService localLog;

    // ================= 导入 =================

    public Map<String, Object> importFile(String draftId, String filename, byte[] bytes, String controlParam,
                                           Boolean importBookParam, String roleParam) throws Exception {
        draftService.readMeta(draftId);
        String nameForLog = filename == null ? "upload" : filename;
        if (bytes == null || bytes.length == 0) throw new IllegalArgumentException("File is empty: " + nameForLog);
        if (bytes.length > MAX_CARD_BYTES) throw new IllegalArgumentException("File exceeds the 5MB limit: " + nameForLog);
        boolean isPng = startsWithPng(bytes);
        String jsonText;
        if (isPng) {
            jsonText = extractPngCardJson(bytes);
        } else {
            jsonText = new String(bytes, StandardCharsets.UTF_8).trim();
        }
        if (jsonText == null || jsonText.isBlank()) {
            throw new IllegalArgumentException("No SillyTavern card payload found in file: " + nameForLog);
        }
        JsonNode root;
        try {
            root = om.readTree(jsonText);
        } catch (Exception e) {
            throw new IllegalArgumentException("File is not valid SillyTavern JSON: " + e.getMessage());
        }
        if (root == null || !root.isObject()) {
            throw new IllegalArgumentException("File is not a JSON object: " + nameForLog);
        }

        JsonNode card = extractCardData(root);
        JsonNode book = extractBookNode(root, card);
        boolean importBook = importBookParam == null || importBookParam;
        if (card == null && book == null) {
            throw new IllegalArgumentException("Unsupported file: expected a SillyTavern Character Card (PNG/JSON) or World Info JSON with entries");
        }

        DraftMeta meta = draftService.readMeta(draftId);
        String language = meta.getLanguage();
        Path dir = draftService.draftDirPath(draftId);
        Map<String, String> files = new LinkedHashMap<>();
        List<String> warnings = new ArrayList<>();
        Map<String, Object> characterOut = null;
        String openFile = null;

        if (card != null) {
            Map<String, Object> cardImport = importCharacter(draftId, dir, card, controlParam, roleParam, language,
                    files, warnings);
            @SuppressWarnings("unchecked")
            Map<String, Object> charInfo = (Map<String, Object>) cardImport.get("character");
            characterOut = charInfo;
            openFile = String.valueOf(cardImport.get("openFile"));
        }

        long factsAdded = 0;
        long entriesSkipped = 0;
        if (book != null && (card == null || importBook)) {
            FactImportResult fr = importWorldbook(draftId, dir, book, files, warnings);
            factsAdded = fr.added;
            entriesSkipped = fr.skipped;
        } else if (book != null && !importBook) {
            entriesSkipped = countEntries(book);
        }

        if (files.isEmpty()) {
            throw new IllegalArgumentException("Nothing was imported from file: " + nameForLog);
        }
        String summary = card != null ? "import SillyTavern card" : "import SillyTavern worldbook";
        Map<String, Object> written = draftService.writeFiles(draftId, files, summary, "tavern-import");
        localLog.activity("editor", "tavern_import", ctx("draftId", draftId, "file", nameForLog,
                "characterId", characterOut == null ? "" : characterOut.get("id"),
                "factsAdded", factsAdded, "entriesSkipped", entriesSkipped,
                "revision", written.get("revision")));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("kind", card != null && factsAdded > 0 ? "both" : (card != null ? "character" : "worldbook"));
        if (characterOut != null) out.put("character", characterOut);
        out.put("openFile", openFile);
        out.put("factsAdded", factsAdded);
        out.put("entriesSkipped", entriesSkipped);
        out.put("warnings", warnings);
        out.put("revision", written.get("revision"));
        out.put("files", written.get("files"));
        return out;
    }

    private Map<String, Object> importCharacter(String draftId, Path dir, JsonNode card, String controlParam,
                                                String roleParam, String language, Map<String, String> files,
                                                List<String> warnings) throws Exception {
        String name = text(card, "name");
        if (name.isBlank()) name = ResourceMessages.get("editor", language, "tavern.default_name");
        if (name.length() > 64) name = name.substring(0, 64);
        String description = text(card, "description");
        String personality = text(card, "personality");
        String scenario = text(card, "scenario");
        String firstMes = text(card, "first_mes");
        String mesExample = text(card, "mes_example");
        String systemPrompt = text(card, "system_prompt");
        String creatorNotes = text(card, "creator_notes");
        String creator = text(card, "creator");
        String version = text(card, "character_version");

        String id = generateUniqueCharacterId(dir, card, name);
        String role = roleParam == null ? "" : roleParam.trim();
        if (role.isBlank()) role = deriveRole(description, personality, creatorNotes, name, language);
        if (role.length() > 160) role = role.substring(0, 160);
        String control = controlParam == null ? "AI" : controlParam.trim().toUpperCase(Locale.ROOT);
        if (!List.of("AI", "PLAYER").contains(control)) control = "AI";

        ObjectNode pub = om.createObjectNode();
        pub.put("id", id);
        pub.put("name", name);
        pub.put("publicName", name);
        pub.put("kind", "INDIVIDUAL");
        pub.put("control", control);
        pub.putArray("templates");
        ObjectNode pd = pub.putObject("data");
        pd.put("role", role);
        pd.putArray("aliases");
        pd.put("known", true);

        ObjectNode sec = om.createObjectNode();
        sec.put("id", id);
        sec.put("trueName", name);
        sec.put("trueIdentity", role);
        ObjectNode sd = sec.putObject("data");
        sd.put("persona", composePersona(language, name, description, personality, scenario, systemPrompt, creator, version));
        sd.put("examples", composeExamples(language, mesExample, firstMes));
        sd.putArray("secrets");
        ObjectNode stats = sd.putObject("stats");
        stats.put("hp", 100);
        stats.put("stability", 100);
        sd.putArray("items");
        sd.putArray("abilities");
        ObjectNode motives = sd.putObject("motives");
        ObjectNode current = motives.putObject("current");
        current.put("text", personality.length() > 300 ? personality.substring(0, 300) : personality);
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

        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Object> charInfo = new LinkedHashMap<>();
        charInfo.put("id", id);
        charInfo.put("name", name);
        charInfo.put("control", control);
        charInfo.put("role", role);
        out.put("character", charInfo);
        out.put("openFile", "characters/" + id + "/public.json");
        return out;
    }

    private String deriveRole(String description, String personality, String creatorNotes, String name, String language) {
        String src = !description.isBlank() ? description : (!personality.isBlank() ? personality : creatorNotes);
        if (!src.isBlank()) {
            String first = src.lines().map(String::trim).filter(s -> !s.isBlank()).findFirst().orElse("");
            first = first.replaceFirst("^#+\\s*", "").replaceAll("\\s+", " ").trim();
            if (first.length() > 80) first = first.substring(0, 80);
            if (!first.isBlank()) return first;
        }
        return ResourceMessages.get("editor", language, "tavern.default_role");
    }

    private String composePersona(String language, String name, String description, String personality,
                                  String scenario, String systemPrompt, String creator, String version) {
        StringBuilder sb = new StringBuilder();
        sb.append("# ").append(name).append("\n\n");
        if (!description.isBlank()) {
            sb.append(description.trim()).append("\n\n");
        }
        if (!personality.isBlank()) {
            sb.append(ResourceMessages.get("editor", language, "tavern.persona.personality_heading"))
                    .append("\n\n").append(personality.trim()).append("\n\n");
        }
        if (!scenario.isBlank()) {
            sb.append(ResourceMessages.get("editor", language, "tavern.persona.scenario_heading"))
                    .append("\n\n").append(scenario.trim()).append("\n\n");
        }
        if (!systemPrompt.isBlank()) {
            sb.append(ResourceMessages.get("editor", language, "tavern.persona.system_prompt_heading"))
                    .append("\n\n").append(systemPrompt.trim()).append("\n\n");
        }
        if (!creator.isBlank() || !version.isBlank()) {
            sb.append(ResourceMessages.get("editor", language, "tavern.persona.source_heading")).append("\n\n")
                    .append(ResourceMessages.get("editor", language, "tavern.persona.source_base"));
            if (!creator.isBlank()) {
                sb.append(ResourceMessages.format("editor", language, "tavern.persona.source_creator",
                        Map.of("creator", creator.trim())));
            }
            if (!version.isBlank()) {
                sb.append(ResourceMessages.format("editor", language, "tavern.persona.source_version",
                        Map.of("version", version.trim())));
            }
            sb.append("\n");
        }
        return sb.toString().trim();
    }

    private String composeExamples(String language, String mesExample, String firstMes) {
        StringBuilder sb = new StringBuilder();
        if (!mesExample.isBlank()) {
            sb.append(ResourceMessages.get("editor", language, "tavern.examples.heading"))
                    .append("\n\n").append(mesExample.trim());
        }
        if (!firstMes.isBlank()) {
            if (sb.length() > 0) sb.append("\n\n");
            sb.append(ResourceMessages.get("editor", language, "tavern.first_message.heading"))
                    .append("\n\n").append(firstMes.trim());
        }
        return sb.toString();
    }

    private FactImportResult importWorldbook(String draftId, Path dir, JsonNode book, Map<String, String> files,
                                             List<String> warnings) throws Exception {
        Path worldFile = dir.resolve("world/world.json");
        ObjectNode world;
        FileStore store = draftService.fileStore();
        if (store.isRegularFile(worldFile)) {
            JsonNode parsed = om.readTree(store.readString(worldFile));
            if (parsed instanceof ObjectNode o) world = o;
            else throw new IllegalStateException("world/world.json is not a JSON object");
        } else {
            world = om.createObjectNode();
        }
        ArrayNode facts = world.path("facts").isArray() ? (ArrayNode) world.get("facts") : world.putArray("facts");
        Set<String> existingIds = new LinkedHashSet<>();
        Set<String> existingTexts = new LinkedHashSet<>();
        for (JsonNode f : facts) {
            String fid = f.path("id").asText("").trim();
            if (!fid.isEmpty()) existingIds.add(fid);
            String ftxt = normalizeForCompare(f.path("text").asText(""));
            if (!ftxt.isEmpty()) existingTexts.add(ftxt);
        }
        List<JsonNode> entries = collectEntries(book);
        long added = 0;
        long skipped = 0;
        int splitCount = 0;
        for (JsonNode e : entries) {
            if (!isEntryEnabled(e)) {
                skipped++;
                continue;
            }
            String content = e.path("content").asText("").trim();
            if (content.isBlank()) {
                skipped++;
                continue;
            }
            List<String> keywords = extractKeywords(e);
            List<String> chunks = splitContent(content, CHUNK_SIZE);
            if (chunks.size() > 1) splitCount++;
            boolean anyAddedForEntry = false;
            for (String chunk : chunks) {
                String norm = normalizeForCompare(chunk);
                if (norm.isEmpty() || existingTexts.contains(norm)) continue;
                String factId = generateFactId(existingIds);
                ObjectNode fact = facts.addObject();
                fact.put("id", factId);
                fact.put("text", chunk.length() > MAX_FACT_TEXT ? chunk.substring(0, MAX_FACT_TEXT) : chunk);
                ArrayNode kw = fact.putArray("keywords");
                for (String k : keywords) kw.add(k);
                existingIds.add(factId);
                existingTexts.add(norm);
                added++;
                anyAddedForEntry = true;
            }
            if (!anyAddedForEntry && !chunks.isEmpty()) skipped++;
        }
        if (added > 0) {
            files.put("world/world.json", om.writerWithDefaultPrettyPrinter().writeValueAsString(world) + "\n");
        }
        if (splitCount > 0) warnings.add(splitCount + " long lorebook entries were split into multiple facts (<=1000 chars each)");
        if (skipped > 0) warnings.add(skipped + " lorebook entries were skipped (disabled, empty or duplicate)");
        return new FactImportResult(added, skipped);
    }

    private record FactImportResult(long added, long skipped) {}

    private List<JsonNode> collectEntries(JsonNode book) {
        List<JsonNode> out = new ArrayList<>();
        if (book == null) return out;
        JsonNode entries = book.path("entries");
        if (entries.isObject()) {
            entries.fields().forEachRemaining(e -> {
                if (e.getValue() != null && e.getValue().isObject()) out.add(e.getValue());
            });
        } else if (entries.isArray()) {
            for (JsonNode n : entries) if (n != null && n.isObject()) out.add(n);
        }
        return out;
    }

    private long countEntries(JsonNode book) {
        return collectEntries(book).size();
    }

    private boolean isEntryEnabled(JsonNode e) {
        if (e.has("disable") && e.path("disable").asBoolean(false)) return false;
        if (e.has("enabled") && !e.path("enabled").asBoolean(true)) return false;
        return true;
    }

    private List<String> extractKeywords(JsonNode e) {
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        collectKeys(e.path("keys"), keys);
        collectKeys(e.path("key"), keys);
        collectKeys(e.path("keysecondary"), keys);
        List<String> out = new ArrayList<>();
        for (String k : keys) {
            String v = k.trim();
            if (v.isEmpty()) continue;
            if (v.length() > 64) v = v.substring(0, 64);
            if (out.size() >= 20) break;
            out.add(v);
        }
        return out;
    }

    private void collectKeys(JsonNode node, Set<String> out) {
        if (node == null || node.isMissingNode() || node.isNull()) return;
        if (node.isArray()) {
            for (JsonNode n : node) {
                if (n != null && n.isTextual() && !n.asText("").isBlank()) out.add(n.asText());
            }
        } else if (node.isTextual()) {
            for (String part : node.asText("").split(",")) {
                if (!part.isBlank()) out.add(part);
            }
        }
    }

    private List<String> splitContent(String content, int maxLen) {
        String normalized = content.replace("\r\n", "\n").replace('\r', '\n').trim();
        List<String> out = new ArrayList<>();
        if (normalized.length() <= maxLen) {
            out.add(normalized);
            return out;
        }
        int start = 0;
        while (start < normalized.length()) {
            int end = Math.min(normalized.length(), start + maxLen);
            if (end < normalized.length()) {
                int split = -1;
                int floor = start + maxLen / 2;
                for (int i = end - 1; i >= floor; i--) {
                    char c = normalized.charAt(i);
                    if (c == '\n' || c == '。' || c == '！' || c == '？' || c == '.' || c == '!' || c == '?') {
                        split = i + 1;
                        break;
                    }
                }
                if (split > start) end = split;
            }
            String piece = normalized.substring(start, end).trim();
            if (!piece.isEmpty()) out.add(piece);
            start = end;
            while (start < normalized.length() && Character.isWhitespace(normalized.charAt(start))) start++;
        }
        return out;
    }

    private String normalizeForCompare(String s) {
        return s == null ? "" : s.replaceAll("\\s+", " ").trim();
    }

    private String generateUniqueCharacterId(Path dir, JsonNode card, String name) {
        FileStore store = draftService.fileStore();
        String preferred = card.path("id").asText("").trim();
        if (preferred.matches("^[A-Za-z0-9_]{1,16}$") && !store.exists(dir.resolve("characters").resolve(preferred))) {
            return preferred;
        }
        Set<String> used = new LinkedHashSet<>();
        Path chars = dir.resolve("characters");
        if (store.isDirectory(chars)) {
            try {
                for (Path p : store.list(chars)) if (store.isDirectory(p)) used.add(p.getFileName().toString());
            } catch (Exception ignored) {
                log.debug("扫描角色目录失败（{}）：{}", chars, ignored.getMessage());
            }
        }
        for (int attempt = 0; attempt < 20; attempt++) {
            String id = "c_" + randomId(7);
            if (!used.contains(id) && !draftService.fileStore().exists(chars.resolve(id))) return id;
        }
        return "c_" + randomId(10);
    }

    private String generateFactId(Set<String> used) {
        for (int attempt = 0; attempt < 50; attempt++) {
            String id = "fct_" + randomId(7);
            if (!used.contains(id)) return id;
        }
        return "fct_" + randomId(10);
    }

    private String randomId(int len) {
        StringBuilder sb = new StringBuilder(len);
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < len; i++) sb.append(ID_CHARS.charAt(r.nextInt(ID_CHARS.length())));
        return sb.toString();
    }

    private JsonNode extractCardData(JsonNode root) {
        JsonNode data = root.path("data");
        String spec = root.path("spec").asText("");
        if (data.isObject() && (spec.toLowerCase(Locale.ROOT).startsWith("chara_card") || data.has("name"))) {
            return data;
        }
        if (root.has("name") && (root.has("description") || root.has("personality") || root.has("first_mes") || root.has("mes_example"))) {
            return root;
        }
        return null;
    }

    private JsonNode extractBookNode(JsonNode root, JsonNode card) {
        if (card != null && card.path("character_book").isObject()) return card.path("character_book");
        if (root.path("character_book").isObject()) return root.path("character_book");
        if (root.path("entries").isObject() || root.path("entries").isArray()) return root;
        return null;
    }

    private String extractPngCardJson(byte[] bytes) {
        try {
            ImageMetadata metadata = Imaging.getMetadata(new ByteArrayInputStream(bytes), "png");
            if (metadata == null) return null;
            String fallback = null;
            for (ImageMetadata.ImageMetadataItem item : metadata.getItems()) {
                if (!(item instanceof GenericImageMetadata.GenericImageMetadataItem kv)) continue;
                String keyword = kv.getKeyword() == null ? "" : kv.getKeyword().trim().toLowerCase(Locale.ROOT);
                if (!List.of("ccv3", "chara").contains(keyword)) continue;
                String raw = kv.getText() == null ? "" : kv.getText().trim();
                if (raw.isEmpty()) continue;
                String decoded = raw;
                if (!raw.startsWith("{")) {
                    try {
                        decoded = new String(Base64.getDecoder().decode(raw), StandardCharsets.UTF_8);
                    } catch (IllegalArgumentException e) {
                        try {
                            decoded = new String(Base64.getMimeDecoder().decode(raw), StandardCharsets.UTF_8);
                        } catch (IllegalArgumentException ignored) {
                            // 非法 Base64 变体，尝试下一种解码失败则跳过该 chunk
                            continue;
                        }
                    }
                }
                if ("ccv3".equals(keyword)) return decoded;
                if (fallback == null) fallback = decoded;
            }
            if (fallback == null) {
                throw new IllegalArgumentException("PNG does not contain a SillyTavern card chunk (chara / ccv3)");
            }
            return fallback;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Failed to read PNG metadata: " + e.getMessage());
        }
    }

    private boolean startsWithPng(byte[] bytes) {
        if (bytes.length < PNG_SIGNATURE.length) return false;
        for (int i = 0; i < PNG_SIGNATURE.length; i++) {
            if (bytes[i] != PNG_SIGNATURE[i]) return false;
        }
        return true;
    }

    private String text(JsonNode node, String field) {
        if (node == null || !node.has(field)) return "";
        JsonNode v = node.get(field);
        return v == null || v.isNull() ? "" : v.asText("").trim();
    }

    // ================= 导出 =================

    public String exportWorldbook(String draftId) throws Exception {
        Path dir = draftService.draftDirPath(draftId);
        Path worldFile = dir.resolve("world/world.json");
        FileStore store = draftService.fileStore();
        JsonNode world = store.isRegularFile(worldFile) ? om.readTree(store.readString(worldFile)) : om.createObjectNode();
        ObjectNode root = om.createObjectNode();
        ObjectNode entries = root.putObject("entries");
        ArrayNode facts = world.path("facts").isArray() ? (ArrayNode) world.path("facts") : om.createArrayNode();
        int uid = 0;
        for (JsonNode f : facts) {
            if (f == null || !f.isObject()) continue;
            String text = f.path("text").asText("").trim();
            if (text.isBlank()) continue;
            String factId = f.path("id").asText("fact_" + uid);
            ObjectNode e = worldEntry(uid, factId, text, f.path("keywords"), uid);
            entries.set(String.valueOf(uid), e);
            uid++;
        }
        return om.writerWithDefaultPrettyPrinter().writeValueAsString(root) + "\n";
    }

    public String exportCharacterCard(String draftId, String characterId) throws Exception {
        if (characterId == null || !characterId.matches("^[A-Za-z0-9_]{1,16}$")) {
            throw new IllegalArgumentException("Invalid character id");
        }
        Map<String, Object> pubFile = draftService.readFile(draftId, "characters/" + characterId + "/public.json");
        if (!Boolean.TRUE.equals(pubFile.get("exists"))) {
            throw new IllegalArgumentException("Character not found in this draft: " + characterId);
        }
        String pubJson = String.valueOf(pubFile.get("content"));
        String secJson = String.valueOf(draftService.readFile(draftId, "characters/" + characterId + "/secret.json").get("content"));
        JsonNode pub = om.readTree(pubJson);
        JsonNode sec = om.readTree(secJson);
        String name = pub.path("name").asText(pub.path("publicName").asText(characterId));
        String role = pub.path("data").path("role").asText("");
        String persona = sec.path("data").path("persona").asText("");
        String examples = sec.path("data").path("examples").asText("");

        ObjectNode root = om.createObjectNode();
        root.put("spec", "chara_card_v2");
        root.put("spec_version", "2.0");
        ObjectNode data = root.putObject("data");
        data.put("name", name);
        data.put("description", persona);
        data.put("personality", "");
        data.put("scenario", role);
        data.put("first_mes", "");
        data.put("mes_example", examples);
        data.put("creator_notes", "Exported from Wanxiang Engine");
        data.put("system_prompt", "");
        data.put("post_history_instructions", "");
        data.putArray("alternate_greetings");
        data.putArray("tags").add("wanxiang");
        data.put("creator", "Wanxiang Engine");
        data.put("character_version", "1.0");
        data.putObject("extensions");

        // 附带世界事实作为 V2 character_book（entries 为数组格式）
        Path dir = draftService.draftDirPath(draftId);
        Path worldFile = dir.resolve("world/world.json");
        FileStore store = draftService.fileStore();
        if (store.isRegularFile(worldFile)) {
            JsonNode world = om.readTree(store.readString(worldFile));
            ArrayNode facts = world.path("facts").isArray() ? (ArrayNode) world.path("facts") : null;
            if (facts != null && !facts.isEmpty()) {
                ObjectNode book = data.putObject("character_book");
                book.put("name", "Worldbook");
                ArrayNode entries = book.putArray("entries");
                int idx = 0;
                for (JsonNode f : facts) {
                    if (f == null || !f.isObject()) continue;
                    String text = f.path("text").asText("").trim();
                    if (text.isBlank()) continue;
                    ObjectNode e = entries.addObject();
                    e.putArray("keys");
                    for (JsonNode k : f.path("keywords")) {
                        if (k != null && k.isTextual() && !k.asText("").isBlank()) ((ArrayNode) e.get("keys")).add(k.asText());
                    }
                    e.put("content", text);
                    e.put("enabled", true);
                    e.put("insertion_order", idx * 100);
                    e.put("comment", f.path("id").asText("fact_" + idx));
                    e.put("id", idx);
                    idx++;
                }
                if (entries.isEmpty()) data.remove("character_book");
            }
        }
        return om.writerWithDefaultPrettyPrinter().writeValueAsString(root) + "\n";
    }

    private ObjectNode worldEntry(int uid, String comment, String content, JsonNode keywords, int order) {
        ObjectNode e = om.createObjectNode();
        e.put("uid", uid);
        ArrayNode key = e.putArray("key");
        if (keywords != null && keywords.isArray()) {
            for (JsonNode k : keywords) {
                if (k != null && k.isTextual() && !k.asText("").isBlank()) key.add(k.asText());
            }
        }
        e.putArray("keysecondary");
        e.put("comment", comment);
        e.put("content", content);
        e.put("constant", false);
        e.put("selective", true);
        e.put("order", order * 100);
        e.put("position", 0);
        e.put("disable", false);
        e.put("excludeRecursion", false);
        e.put("preventRecursion", false);
        e.put("delayUntilRecursion", 0);
        e.put("probability", 100);
        e.put("useProbability", true);
        e.put("depth", 4);
        e.put("group", "");
        e.put("groupOverride", false);
        e.put("groupWeight", 100);
        e.put("scanDepth", 3);
        e.put("caseSensitive", false);
        e.put("matchWholeWords", false);
        e.put("useGroupScoring", false);
        e.put("automationId", "");
        e.put("role", 0);
        e.put("sticky", 0);
        e.put("cooldown", 0);
        e.put("delay", 0);
        return e;
    }

    private Map<String, Object> ctx(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(String.valueOf(kv[i]), kv[i + 1]);
        return m;
    }
}
