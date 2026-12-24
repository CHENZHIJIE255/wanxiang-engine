package com.wanxiang.engine.editor.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.editor.draft.DraftService;
import com.wanxiang.engine.editor.protocol.ToolOutcome;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;

/** 编辑器 Agent 写入/补丁/重命名/删除/回滚/克隆类工具。 */
@Slf4j
final class EditorWriteToolHandler {

    private final DraftService draftService;
    private final ObjectMapper om;

    EditorWriteToolHandler(DraftService draftService, ObjectMapper om) {
        this.draftService = draftService;
        this.om = om;
    }

    ToolOutcome toolDeleteFile(String draftId, Map<String, Object> args) throws Exception {
        String file = EditorArgUtils.arg(args, "file", "path");
        if (file.isBlank()) {
            return ToolOutcome.fail("MISSING_ARGUMENT", "file is required", "Provide the relative file path inside the draft (for example scenario.json).");
        }
        Map<String, Object> r = draftService.deleteFile(draftId, file, "agent");
        return ToolOutcome.ok(EditorToolSupport.toJsonSafe(om, r));
    }

    ToolOutcome toolWriteFile(String draftId, Map<String, Object> args) throws Exception {
        String file = EditorArgUtils.arg(args, "file", "path");
        if (file.isBlank()) return ToolOutcome.fail("MISSING_ARGUMENT", "file is required", "Provide the relative file path inside the draft (for example scenario.json).");
        if (!args.containsKey("content")) return ToolOutcome.fail("MISSING_ARGUMENT", "content is required", "Include the complete file text in the content field.");
        String content = args.get("content") == null ? "" : String.valueOf(args.get("content"));
        Map<String, Object> r = draftService.writeFile(draftId, file, content, "agent write", "agent");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("written", true);
        out.put("path", r.get("path"));
        out.put("revision", r.get("revision"));
        out.put("size", r.get("size"));
        return ToolOutcome.ok(EditorToolSupport.toJsonSafe(om, out));
    }


    ToolOutcome toolWriteFiles(String draftId, Map<String, Object> args) throws Exception {
        Object raw = args.containsKey("files") ? args.get("files") : args.get("writes");
        Map<String, String> files = new LinkedHashMap<>();
        if (raw instanceof List<?> list) {
            if (list.isEmpty()) return ToolOutcome.fail("files array is empty");
            if (list.size() > 40) return ToolOutcome.fail("Too many files in one write_files call (limit 40)");
            for (Object item : list) {
                if (!(item instanceof Map<?, ?> m)) return ToolOutcome.fail("Each files entry must be {\"file\":\"...\",\"content\":\"...\"}");
                Object fp = m.get("file") != null ? m.get("file") : (m.get("path") != null ? m.get("path") : m.get("name"));
                if (fp == null || String.valueOf(fp).isBlank()) return ToolOutcome.fail("Each files entry needs a file path");
                Object content = m.containsKey("content") ? m.get("content") : m.get("text");
                if (content == null) return ToolOutcome.fail("Each files entry needs content: " + fp);
                files.put(String.valueOf(fp), String.valueOf(content));
            }
        } else if (raw instanceof Map<?, ?> map) {
            if (map.isEmpty()) return ToolOutcome.fail("files object is empty");
            if (map.size() > 40) return ToolOutcome.fail("Too many files in one write_files call (limit 40)");
            for (Map.Entry<?, ?> e : map.entrySet()) {
                String fp = String.valueOf(e.getKey());
                Object value = e.getValue();
                if (value instanceof Map<?, ?> vm && vm.containsKey("content")) value = vm.get("content");
                if (value == null) return ToolOutcome.fail("Missing content for file: " + fp);
                files.put(fp, String.valueOf(value));
            }
        } else {
            return ToolOutcome.fail("files must be an array of {file, content} or an object mapping paths to content");
        }
        Map<String, Object> r = draftService.writeFiles(draftId, files, "agent batch write", "agent");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("written", true);
        out.put("count", files.size());
        out.put("files", r.get("files"));
        out.put("revision", r.get("revision"));
        return ToolOutcome.ok(EditorToolSupport.toJsonSafe(om, out));
    }


    ToolOutcome toolPatchFile(String draftId, Map<String, Object> args) throws Exception {
        String file = EditorArgUtils.arg(args, "file", "path");
        if (file.isBlank()) return ToolOutcome.fail("MISSING_ARGUMENT", "file is required", "Provide the relative file path inside the draft (for example scenario.json).");
        String oldText = EditorArgUtils.arg(args, "oldText", "old_string", "old");
        String newText = EditorArgUtils.arg(args, "newText", "new_string", "new");
        if (oldText.isEmpty()) return ToolOutcome.fail("MISSING_ARGUMENT", "oldText is required", "Read the file first and pass the exact text to replace.");
        boolean replaceAll = EditorArgUtils.boolArg(args, "replaceAll", "replace_all");
        Map<String, Object> r = draftService.patchFile(draftId, file, oldText, newText, replaceAll, "agent");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("patched", true);
        out.put("path", r.get("path"));
        out.put("revision", r.get("revision"));
        out.put("size", r.get("size"));
        return ToolOutcome.ok(EditorToolSupport.toJsonSafe(om, out));
    }


    ToolOutcome toolPatchJson(String draftId, Map<String, Object> args) throws Exception {
        String file = EditorArgUtils.arg(args, "file", "path");
        if (file.isBlank()) return ToolOutcome.fail("MISSING_ARGUMENT", "file is required", "Provide the relative .json path inside the draft.");
        String pointer = EditorArgUtils.arg(args, "pointer", "path_pointer");
        String op = EditorArgUtils.arg(args, "op", "operation").trim().toLowerCase(Locale.ROOT);
        if (op.isBlank()) op = "set";
        boolean hasValue = args != null && args.containsKey("value");
        JsonNode value = hasValue ? om.valueToTree(args.get("value")) : null;
        Map<String, Object> cur = draftService.readFile(draftId, file);
        if (!Boolean.TRUE.equals(cur.get("exists"))) return ToolOutcome.fail("FILE_NOT_FOUND", "File does not exist: " + file, "Call list_files to see existing draft paths before editing.");
        String updated;
        try {
            updated = EditorToolSupport.applyJsonPatchText(om, String.valueOf(cur.get("content")), pointer, op, value, hasValue);
        } catch (IllegalArgumentException e) {
            return ToolOutcome.fail("PATCH_FAILED", e.getMessage(), "Call read_json/outline first to confirm the exact JSON pointer and current value.");
        }
        Map<String, Object> w = draftService.writeFile(draftId, file, updated, "agent patch_json " + pointer, "agent");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("patched", true);
        out.put("path", w.get("path"));
        out.put("pointer", pointer);
        out.put("op", op);
        out.put("revision", w.get("revision"));
        out.put("size", w.get("size"));
        return ToolOutcome.ok(EditorToolSupport.toJsonSafe(om, out));
    }


    ToolOutcome toolPatchFiles(String draftId, Map<String, Object> args) throws Exception {
        Object raw = args == null ? null : args.get("patches");
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            return ToolOutcome.fail("MISSING_ARGUMENT", "patches is required and must be a non-empty array", "Pass patches as an array of {file, oldText, newText} or {file, pointer, op, value}.");
        }
        if (list.size() > 50) return ToolOutcome.fail("INVALID_ARGUMENT", "Too many patches in one call (limit 50)", "Split into smaller batches.");
        Map<String, String> working = new LinkedHashMap<>();
        Map<String, String> normalizedCache = new LinkedHashMap<>();
        List<Map<String, Object>> applied = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> pm)) return ToolOutcome.fail("INVALID_ARGUMENT", "Each patch must be an object", "Pass an array of patch objects.");
            String rawFile = EditorToolSupport.mapArg(pm, "file", "path");
            if (rawFile.isBlank()) return ToolOutcome.fail("MISSING_ARGUMENT", "Each patch needs a file path", "Add a file field to every patch.");
            String file = normalizedCache.get(rawFile);
            String content;
            if (file != null && working.containsKey(file)) {
                content = working.get(file);
            } else {
                Map<String, Object> cur = draftService.readFile(draftId, rawFile);
                if (!Boolean.TRUE.equals(cur.get("exists"))) return ToolOutcome.fail("FILE_NOT_FOUND", "File does not exist: " + rawFile, "Call list_files to see existing draft paths before editing.");
                file = String.valueOf(cur.get("path"));
                normalizedCache.put(rawFile, file);
                content = working.containsKey(file) ? working.get(file) : String.valueOf(cur.get("content"));
            }
            String pointer = EditorToolSupport.mapArg(pm, "pointer", "path_pointer");
            try {
                if (!pointer.isBlank()) {
                    String op = EditorToolSupport.mapArg(pm, "op", "operation").trim().toLowerCase(Locale.ROOT);
                    if (op.isBlank()) op = "set";
                    boolean hasValue = pm.containsKey("value");
                    JsonNode value = hasValue ? om.valueToTree(pm.get("value")) : null;
                    content = EditorToolSupport.applyJsonPatchText(om, content, pointer, op, value, hasValue);
                } else {
                    String oldText = EditorToolSupport.mapArg(pm, "oldText", "old_string", "old");
                    String newText = EditorToolSupport.mapArg(pm, "newText", "new_string", "new");
                    boolean replaceAll = EditorToolSupport.mapBool(pm, "replaceAll", "replace_all");
                    if (oldText.isEmpty()) throw new IllegalArgumentException("Text patch needs oldText (or JSON patch needs pointer): " + file);
                    content = EditorToolSupport.applyTextPatch(content, oldText, newText, replaceAll, file);
                }
            } catch (IllegalArgumentException e) {
                return ToolOutcome.fail("PATCH_FAILED", e.getMessage(), "No files were changed; fix this patch and retry.");
            }
            working.put(file, content);
            applied.add(new LinkedHashMap<>(Map.of("file", file, "pointer", pointer, "textPatch", pointer.isBlank())));
        }
        Map<String, Object> w = draftService.writeFiles(draftId, working, "agent patch_files (" + working.size() + " files)", "agent");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("patched", true);
        out.put("count", applied.size());
        out.put("files", w.get("files"));
        out.put("revision", w.get("revision"));
        return ToolOutcome.ok(EditorToolSupport.toJsonSafe(om, out));
    }


    ToolOutcome toolRenameFile(String draftId, Map<String, Object> args) throws Exception {
        String from = EditorArgUtils.arg(args, "from", "file", "path");
        String to = EditorArgUtils.arg(args, "to", "newPath", "new_path");
        if (from.isBlank() || to.isBlank()) return ToolOutcome.fail("MISSING_ARGUMENT", "from and to are required", "Provide current and new relative paths.");
        Map<String, Object> r = draftService.renameFile(draftId, from, to, "agent");
        return ToolOutcome.ok(EditorToolSupport.toJsonSafe(om, r));
    }


    ToolOutcome toolDeleteFiles(String draftId, Map<String, Object> args) throws Exception {
        Object raw = args == null ? null : args.get("files");
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            return ToolOutcome.fail("MISSING_ARGUMENT", "files is required and must be a non-empty array", "Pass files as an array of relative paths.");
        }
        if (list.size() > 40) return ToolOutcome.fail("INVALID_ARGUMENT", "Too many files in one delete_files call (limit 40)", "Split into smaller batches.");
        List<String> paths = new ArrayList<>();
        for (Object o : list) {
            if (o == null || String.valueOf(o).isBlank()) continue;
            paths.add(String.valueOf(o));
        }
        if (paths.isEmpty()) return ToolOutcome.fail("MISSING_ARGUMENT", "files is required", "Pass at least one file path.");
        Map<String, Object> r = draftService.deleteFiles(draftId, paths, "agent");
        return ToolOutcome.ok(EditorToolSupport.toJsonSafe(om, r));
    }


    ToolOutcome toolRevertFile(String draftId, Map<String, Object> args) throws Exception {
        String file = EditorArgUtils.arg(args, "file", "path");
        if (file.isBlank()) return ToolOutcome.fail("MISSING_ARGUMENT", "file is required", "Provide the relative file path to restore.");
        int revision = EditorArgUtils.intArg(args, "revision", "rev", -1);
        if (revision < 0) return ToolOutcome.fail("MISSING_ARGUMENT", "revision is required", "Provide the revision number from list_revisions.");
        Map<String, Object> r = draftService.revertFile(draftId, file, revision, "agent");
        return ToolOutcome.ok(EditorToolSupport.toJsonSafe(om, r));
    }


    ToolOutcome toolCloneCharacter(String draftId, Map<String, Object> args) throws Exception {
        String baseId = EditorArgUtils.arg(args, "baseId", "base_id", "from").trim();
        String name = EditorArgUtils.arg(args, "name").trim();
        if (baseId.isBlank()) return ToolOutcome.fail("MISSING_ARGUMENT", "baseId is required", "Provide the existing character id to clone.");
        if (name.isBlank()) return ToolOutcome.fail("MISSING_ARGUMENT", "name is required", "Provide a name for the new character.");
        if (name.length() > 40) return ToolOutcome.fail("INVALID_ARGUMENT", "name must be at most 40 characters", "Shorten the character name.");
        String baseDir = null;
        Set<String> usedIds = new LinkedHashSet<>();
        Set<String> usedNames = new LinkedHashSet<>();
        for (Map<String, Object> f : draftService.listFiles(draftId)) {
            String path = String.valueOf(f.get("path"));
            if (!path.matches("characters/[^/]+/public\\.json")) continue;
            try {
                Map<String, Object> rf = draftService.readFile(draftId, path);
                if (!Boolean.TRUE.equals(rf.get("exists"))) continue;
                JsonNode pj = om.readTree(String.valueOf(rf.get("content")));
                String pid = pj.path("id").asText("");
                if (!pid.isBlank()) usedIds.add(pid);
                if (!pj.path("name").asText("").isBlank()) usedNames.add(pj.path("name").asText(""));
                if (baseId.equals(pid)) baseDir = path.substring(0, path.length() - "/public.json".length());
            } catch (Exception ignored) {
                log.debug("扫描角色卡失败：{}（{}）", path, ignored.getMessage());
            }
        }
        if (baseDir == null) return ToolOutcome.fail("FILE_NOT_FOUND", "Base character not found: " + baseId, "Call draft_index or list_files to see character ids.");
        if (usedNames.contains(name)) return ToolOutcome.fail("INVALID_ARGUMENT", "Character name already exists: " + name, "Choose a unique character name.");
        String newId = EditorArgUtils.arg(args, "id", "newId", "new_id").trim();
        if (newId.isBlank()) {
            for (int i = 0; i < 50; i++) {
                String candidate = "c_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
                if (!usedIds.contains(candidate)) { newId = candidate; break; }
            }
        } else {
            if (!newId.matches("^[A-Za-z0-9_]{1,16}$")) {
                return ToolOutcome.fail("INVALID_ARGUMENT", "id must be 1-16 chars of letters/digits/underscore", "Choose another id.");
            }
            if (usedIds.contains(newId)) return ToolOutcome.fail("INVALID_ARGUMENT", "Character id already exists: " + newId, "Choose another id.");
        }
        if (newId.isBlank()) return ToolOutcome.fail("TOOL_ERROR", "Failed to allocate a new character id", "Pass an explicit id.");
        String basePubPath = baseDir + "/public.json";
        String baseSecPath = baseDir + "/secret.json";
        Map<String, Object> pubR = draftService.readFile(draftId, basePubPath);
        Map<String, Object> secR = draftService.readFile(draftId, baseSecPath);
        if (!Boolean.TRUE.equals(pubR.get("exists")) || !Boolean.TRUE.equals(secR.get("exists"))) {
            return ToolOutcome.fail("FILE_NOT_FOUND", "Base character files are incomplete: " + baseDir, "Base character needs public.json and secret.json.");
        }
        JsonNode basePubNode = om.readTree(String.valueOf(pubR.get("content")));
        JsonNode baseSecNode = om.readTree(String.valueOf(secR.get("content")));
        if (!(basePubNode instanceof ObjectNode pub) || !(baseSecNode instanceof ObjectNode sec)) {
            return ToolOutcome.fail("INVALID_JSON", "Base character files must be JSON objects", "Fix the base character first.");
        }
        String oldName = pub.path("name").asText(baseId);
        String role = EditorArgUtils.arg(args, "role").trim();
        String persona = EditorArgUtils.arg(args, "persona");
        String publicNameOverride = EditorArgUtils.arg(args, "publicName", "public_name").trim();
        pub = (ObjectNode) pub.deepCopy();
        pub.put("id", newId);
        pub.put("name", name);
        String oldPublicName = pub.path("publicName").asText("");
        if (!publicNameOverride.isBlank()) pub.put("publicName", publicNameOverride);
        else if (oldPublicName.isBlank() || oldPublicName.equals(oldName) || oldPublicName.equals(baseId)) pub.put("publicName", name);
        if (!pub.has("control") || pub.path("control").asText("").isBlank()) pub.put("control", "AI");
        pub.put("control", "AI");
        if (pub.get("data") instanceof ObjectNode pd) {
            if (!role.isBlank()) pd.put("role", role);
            ArrayNode al = om.createArrayNode();
            al.add(name);
            pd.set("aliases", al);
        }
        sec = (ObjectNode) sec.deepCopy();
        sec.put("id", newId);
        sec.put("trueName", name);
        if (!role.isBlank()) sec.put("trueIdentity", role);
        if (sec.get("data") instanceof ObjectNode sd) {
            if (!persona.isBlank()) sd.put("persona", persona);
            else if (sd.has("persona") && sd.get("persona").isTextual() && !oldName.isBlank()) {
                sd.put("persona", sd.get("persona").asText().replace(oldName, name));
            }
            if (sd.has("examples") && sd.get("examples").isTextual() && !oldName.isBlank()) {
                sd.put("examples", sd.get("examples").asText().replace(oldName, name));
            }
            if (sd.get("secrets") instanceof ArrayNode secrets) {
                for (JsonNode sn : secrets) {
                    if (!(sn instanceof ObjectNode so)) continue;
                    String sid = "s_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
                    so.put("id", sid);
                    if (so.get("knownBy") instanceof ArrayNode kb) {
                        for (int i = 0; i < kb.size(); i++) {
                            if (baseId.equals(kb.get(i).asText())) kb.set(i, om.getNodeFactory().textNode(newId));
                        }
                    }
                }
            }
        }
        String relContent = "";
        Map<String, Object> relR = draftService.readFile(draftId, baseDir + "/relations.jsonl");
        if (Boolean.TRUE.equals(relR.get("exists"))) {
            StringBuilder relOut = new StringBuilder();
            for (String line : String.valueOf(relR.get("content")).split("\\r?\\n")) {
                if (line.isBlank()) continue;
                try {
                    JsonNode rn = om.readTree(line);
                    if (rn instanceof ObjectNode ro) {
                        if (ro.has("observer") && baseId.equals(ro.get("observer").asText())) ro.put("observer", newId);
                        if (ro.has("source") && baseId.equals(ro.get("source").asText())) ro.put("source", newId);
                        if (ro.has("subject") && baseId.equals(ro.get("subject").asText())) ro.put("subject", newId);
                    }
                    relOut.append(om.writeValueAsString(rn)).append("\n");
                } catch (Exception ignored) {
                    log.debug("跳过无法解析的关系行：{}", ignored.getMessage());
                }
            }
            relContent = relOut.toString();
        }
        String newDir = "characters/" + newId;
        Map<String, String> files = new LinkedHashMap<>();
        files.put(newDir + "/public.json", om.writerWithDefaultPrettyPrinter().writeValueAsString(pub) + "\n");
        files.put(newDir + "/secret.json", om.writerWithDefaultPrettyPrinter().writeValueAsString(sec) + "\n");
        files.put(newDir + "/relations.jsonl", relContent);
        Map<String, Object> w = draftService.writeFiles(draftId, files, "agent clone_character " + baseId + " -> " + newId, "agent");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("cloned", true);
        out.put("baseId", baseId);
        out.put("id", newId);
        out.put("name", name);
        out.put("files", w.get("files"));
        out.put("revision", w.get("revision"));
        return ToolOutcome.ok(EditorToolSupport.toJsonSafe(om, out));
    }

}
