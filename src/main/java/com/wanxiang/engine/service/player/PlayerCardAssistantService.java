package com.wanxiang.engine.service.player;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.ai.LlmResult;
import com.wanxiang.engine.i18n.ResourceMessages;
import com.wanxiang.engine.ai.LlmService;
import com.wanxiang.engine.service.prompt.PromptComposer;
import com.wanxiang.engine.service.store.FileStore;
import com.wanxiang.engine.service.scenario.ScenarioPromptService;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** AI 写卡助手：只读取当前剧本的公开资料，生成结构化自定义角色卡草稿（不保存、不改状态） */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlayerCardAssistantService {

    private static final int MAX_PUBLIC_CONTEXT = 6500;
    private final ObjectMapper om;
    private final LlmService llmService;
    private final ScenarioRuntimePaths runtimePaths;
    private final ScenarioPromptService scenarioPromptService;
    private final FileStore fileStore;

    private record PublicProfile(String context, Map<String, String> actorNames, Set<String> regionIds,
                                 Set<String> worldItems, int actorCount) {}

    @SuppressWarnings("unchecked")
    public Map<String, Object> assist(Map<String, Object> body) {
        Map<String, Object> req = body == null ? Map.of() : body;
        String instruction = text(req.get("instruction"), 2000);
        if (instruction.isBlank()) throw new IllegalArgumentException("Instruction is required");
        String rawMode = text(req.get("mode"), 20);
        String mode = "fillEmpty".equalsIgnoreCase(rawMode) ? "fillEmpty" : "generate";
        Map<String, Object> currentCard = req.get("card") instanceof Map<?, ?> m
                ? (Map<String, Object>) m : Map.of();
        String excludeActorId = text(req.get("excludeActorId"), 32);

        Path root = runtimePaths.activeScenarioDir();
        PublicProfile profile = buildPublicProfile(root, excludeActorId);
        String lang = scenarioPromptService.language();
        String locale = "en".equalsIgnoreCase(lang) ? "en" : "zh-CN";
        String languageName = ResourceMessages.get("common", lang, "language.name");
        String system = PromptComposer.composePrompt("player_card_assistant", locale)
                .replace("{{language_name}}", languageName)
                .replace("{{language_code}}", lang == null || lang.isBlank() ? "zh-CN" : lang);

        String user = "PUBLIC_SCENARIO_CONTEXT:\n" + profile.context()
                + "\n\nCURRENT_CARD_JSON:\n" + writeJson(sanitizeCurrentCard(currentCard))
                + "\n\nREQUEST_MODE: " + mode
                + "\nUSER_CONCEPT:\n" + instruction
                + "\n\nReturn the card JSON object only.";

        LlmResult result = llmService.chatDetailed(system, user, "player_card");
        String content = result == null ? "" : result.content();
        JsonNode parsed = parseJsonObject(content);
        Map<String, Object> card = normalizeCard(parsed, profile);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("mode", mode);
        out.put("card", card);
        Map<String, Object> usage = new LinkedHashMap<>();
        usage.put("promptTokens", result == null ? 0 : result.promptTokens());
        usage.put("completionTokens", result == null ? 0 : result.completionTokens());
        out.put("usage", usage);
        return out;
    }

    private Map<String, Object> sanitizeCurrentCard(Map<String, Object> raw) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String key : List.of("name", "publicName", "trueName", "trueIdentity", "role", "regionId",
                "gender", "age", "appearance", "persona", "examples", "currentGoal", "ultimateGoal", "arcGoal",
                "coverName", "coverJob", "coverLanguage", "coverAppearance")) {
            if (raw.get(key) != null) out.put(key, text(raw.get(key), 4000));
        }
        for (String key : List.of("aliases", "abilities", "constraints", "coverDocuments")) {
            if (raw.get(key) instanceof List<?> l) out.put(key, l.stream().filter(x -> x != null)
                    .map(String::valueOf).limit(30).toList());
        }
        if (raw.get("itemsDetailed") instanceof List<?> items) {
            List<Map<String, Object>> rows = new ArrayList<>();
            for (Object o : items) {
                if (o instanceof Map<?, ?> m) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("name", text(m.get("name"), 120));
                    row.put("count", m.get("count"));
                    row.put("worldItem", text(m.get("worldItem"), 64));
                    rows.add(row);
                }
                if (rows.size() >= 20) break;
            }
            out.put("itemsDetailed", rows);
        }
        for (String key : List.of("secrets", "beliefs", "relations")) {
            if (raw.get(key) instanceof List<?> l) out.put(key, l.stream().limit(30).toList());
        }
        for (String key : List.of("currentWeight", "ultimateWeight", "arcWeight", "hp", "stability")) {
            if (raw.get(key) != null) out.put(key, raw.get(key));
        }
        return out;
    }

    private PublicProfile buildPublicProfile(Path root, String excludeActorId) {
        Map<String, String> actorNames = new LinkedHashMap<>();
        Set<String> regionIds = new LinkedHashSet<>();
        Set<String> worldItems = new LinkedHashSet<>();
        StringBuilder ctx = new StringBuilder();
        try {
            JsonNode manifest = readJson(root.resolve("scenario.json"));
            String scenarioName = manifest.path("name").asText("");
            String description = manifest.path("description").asText("");
            String lang = manifest.path("language").asText("zh-CN");
            ctx.append("Scenario: ").append(scenarioName).append("\nLanguage: ").append(lang).append("\n");
            if (!description.isBlank()) ctx.append("Pitch: ").append(clip(description, 600)).append("\n");

            // 世界公开信息：只读 regions/factions/commonKnowledge 与公开 docs；不读 facts/anchors/reactions/memberships 等 GM 内容
            JsonNode world = readJson(root.resolve("world/world.json"));
            Map<String, Map<String, Object>> regions = new LinkedHashMap<>();
            Map<String, Map<String, Object>> factions = new LinkedHashMap<>();
            collectRegions(world.path("regions"), regions);
            collectFactions(world.path("factions"), factions);
            readSplitEntities(root.resolve("world/regions"), true, regions);
            readSplitEntities(root.resolve("world/factions"), false, factions);
            for (Map.Entry<String, Map<String, Object>> e : regions.entrySet()) regionIds.add(e.getKey());
            JsonNode itemDocs = world.path("docs").path("items");
            if (itemDocs.isObject()) itemDocs.fieldNames().forEachRemaining(worldItems::add);

            ctx.append("\nPublic regions:\n");
            for (Map<String, Object> r : regions.values()) {
                StringBuilder line = new StringBuilder("- ").append(r.get("id")).append(" ").append(r.get("name"));
                if (r.get("parentId") != null && !String.valueOf(r.get("parentId")).isBlank()) {
                    line.append(" (parent=").append(r.get("parentId")).append(")");
                }
                if (r.get("currency") != null && !String.valueOf(r.get("currency")).isBlank()) {
                    line.append(" currency=").append(r.get("currency"));
                }
                appendKnowledge(line, r.get("commonKnowledge"));
                ctx.append(clip(line.toString(), 360)).append("\n");
            }
            ctx.append("Public factions:\n");
            for (Map<String, Object> f : factions.values()) {
                StringBuilder line = new StringBuilder("- ").append(f.get("id")).append(" ").append(f.get("name"));
                appendKnowledge(line, f.get("commonKnowledge"));
                ctx.append(clip(line.toString(), 300)).append("\n");
            }
            if (!worldItems.isEmpty()) ctx.append("Public worldItem keys (optional): ").append(String.join(", ", worldItems)).append("\n");

            // 公开世界文档（overview / regions / factions）
            StringBuilder docs = new StringBuilder();
            Path worldDoc = safeResolve(root, world.path("docs").path("world").asText(""));
            if (worldDoc != null) appendDoc(docs, "World overview", worldDoc);
            appendDocMap(docs, "Region docs", root, world.path("docs").path("regions"));
            appendDocMap(docs, "Faction docs", root, world.path("docs").path("factions"));
            if (!docs.isEmpty()) ctx.append("\nPublic docs:\n").append(clip(docs.toString(), 2200));

            // 角色只读 public.json；严禁读取 secret.json / relations / impressions
            List<String> actorLines = new ArrayList<>();
            Path chars = root.resolve("characters");
            if (fileStore.isDirectory(chars)) {
                for (Path dir : fileStore.list(chars).stream().filter(fileStore::isDirectory).sorted().toList()) {
                        if (dir.getFileName().toString().startsWith(".")) continue;
                        Path pubFile = dir.resolve("public.json");
                        if (!fileStore.isRegularFile(pubFile)) continue;
                        JsonNode pub = readJson(pubFile);
                        String id = pub.path("id").asText("");
                        if (id.isBlank() || id.equals(excludeActorId)) continue;
                        String name = pub.path("name").asText(id);
                        String publicName = pub.path("publicName").asText(name);
                        JsonNode pd = pub.path("data");
                        String role = pd.path("role").asText("");
                        String regionId = pd.path("regionId").asText("");
                        if (!regionId.isBlank()) regionIds.add(regionId);
                        actorNames.put(id, name);
                        StringBuilder line = new StringBuilder("- ").append(id).append(" ").append(name);
                        if (!publicName.isBlank() && !publicName.equals(name)) line.append(" (public: ").append(publicName).append(")");
                        if (!role.isBlank()) line.append(" role: ").append(role);
                        if (!regionId.isBlank()) line.append(" regionId: ").append(regionId);
                        if (pd.path("gender").isTextual() && !pd.path("gender").asText().isBlank()) line.append(" gender: ").append(pd.path("gender").asText());
                        if (pd.path("age").isTextual() && !pd.path("age").asText().isBlank()) line.append(" age: ").append(pd.path("age").asText());
                        if (pd.path("appearance").isTextual() && !pd.path("appearance").asText().isBlank()) line.append(" appearance: ").append(clip(pd.path("appearance").asText(), 160));
                        JsonNode pubInfo = pd.path("cover");
                        if (pubInfo.isObject() && !pubInfo.isMissingNode()) {
                            String cn = pubInfo.path("name").asText("");
                            if (!cn.isBlank()) line.append(" coverName: ").append(clip(cn, 80));
                        }
                        actorLines.add(clip(line.toString(), 420));
                        if (actorLines.size() >= 24) break;
                }
            }
            ctx.append("\nExisting public characters (ids usable for relations/knownBy):\n");
            if (actorLines.isEmpty()) ctx.append("(none)\n");
            else for (String line : actorLines) ctx.append(line).append("\n");
        } catch (Exception e) {
            log.warn("构建写作助手公开剧本资料失败：{}", e.getMessage());
            throw new IllegalStateException("Failed to build public scenario context: " + e.getMessage(), e);
        }
        return new PublicProfile(clip(ctx.toString(), MAX_PUBLIC_CONTEXT), actorNames, regionIds, worldItems, actorNames.size());
    }

    private void collectRegions(JsonNode arr, Map<String, Map<String, Object>> out) {
        if (arr == null || !arr.isArray()) return;
        for (JsonNode r : arr) {
            if (!r.isObject()) continue;
            String id = text(r.path("id").asText(""), 32);
            if (id.isBlank()) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", id);
            row.put("name", r.path("name").asText(""));
            row.put("parentId", r.path("parentId").asText(""));
            row.put("currency", r.path("currency").asText(""));
            row.put("commonKnowledge", stringArray(r.path("commonKnowledge")));
            out.putIfAbsent(id, row);
        }
    }

    private void collectFactions(JsonNode arr, Map<String, Map<String, Object>> out) {
        if (arr == null || !arr.isArray()) return;
        for (JsonNode f : arr) {
            if (!f.isObject()) continue;
            String id = text(f.path("id").asText(""), 32);
            if (id.isBlank()) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", id);
            row.put("name", f.path("name").asText(""));
            row.put("commonKnowledge", stringArray(f.path("commonKnowledge")));
            out.putIfAbsent(id, row);
        }
    }

    private void readSplitEntities(Path dir, boolean region, Map<String, Map<String, Object>> out) {
        if (!fileStore.isDirectory(dir)) return;
        try {
            for (Path f : fileStore.list(dir).stream().filter(fileStore::isRegularFile).sorted().toList()) {
                String name = f.getFileName().toString();
                if (name.startsWith(".") || !name.endsWith(".json")) continue;
                JsonNode node = readJson(f);
                if (region) collectRegions(om.createArrayNode().add(node), out);
                else collectFactions(om.createArrayNode().add(node), out);
            }
        } catch (Exception e) {
            log.warn("读取公开地区/派系拆分文件失败：{}", e.getMessage());
        }
    }

    private void appendKnowledge(StringBuilder line, Object value) {
        if (value instanceof List<?> list && !list.isEmpty()) {
            List<String> items = new ArrayList<>();
            for (Object o : list) if (o != null && !String.valueOf(o).isBlank()) items.add(String.valueOf(o));
            if (!items.isEmpty()) line.append(" | commonKnowledge: ").append(clip(String.join("; ", items), 260));
        }
    }

    private void appendDocMap(StringBuilder sb, String title, Path root, JsonNode map) {
        if (map == null || !map.isObject()) return;
        StringBuilder part = new StringBuilder();
        map.fields().forEachRemaining(e -> {
            Path p = safeResolve(root, e.getValue().asText(""));
            if (p != null) appendDoc(part, e.getKey(), p);
        });
        if (!part.isEmpty()) sb.append(title).append(":\n").append(part);
    }

    private void appendDoc(StringBuilder sb, String label, Path file) {
        try {
            if (file == null || !fileStore.isRegularFile(file)) return;
            String content = fileStore.readString(file).trim();
            if (content.isBlank()) return;
            sb.append("[").append(label).append("]\n").append(clip(content, 900)).append("\n");
        } catch (Exception ignored) {
            log.debug("读取参考文档失败：{}（{}）", file == null ? "" : file.getFileName(), ignored.getMessage());
        }
    }

    private Path safeResolve(Path root, String rel) {
        if (root == null || rel == null || rel.isBlank()) return null;
        String r = rel.trim().replace('\\', '/');
        if (r.startsWith("/") || r.contains("..")) return null;
        Path p = root.resolve(r).normalize();
        return p.startsWith(root.normalize()) ? p : null;
    }

    private JsonNode readJson(Path file) {
        try {
            if (!fileStore.isRegularFile(file)) return om.createObjectNode();
            return om.readTree(fileStore.readString(file));
        } catch (Exception e) {
            return om.createObjectNode();
        }
    }

    private JsonNode parseJsonObject(String content) {
        String raw = content == null ? "" : content.trim();
        if (raw.startsWith("```")) {
            int nl = raw.indexOf('\n');
            if (nl >= 0) raw = raw.substring(nl + 1);
            if (raw.endsWith("```")) raw = raw.substring(0, raw.length() - 3);
            raw = raw.trim();
        }
        int first = raw.indexOf('{');
        int last = raw.lastIndexOf('}');
        if (first >= 0 && last > first) raw = raw.substring(first, last + 1);
        try {
            JsonNode node = om.readTree(raw);
            if (node == null || !node.isObject()) throw new IllegalStateException("not an object");
            return node;
        } catch (Exception e) {
            throw new IllegalStateException("AI card assistant returned invalid JSON");
        }
    }

    private Map<String, Object> normalizeCard(JsonNode n, PublicProfile profile) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", clip(text(n.path("name").asText(""), 80), 40));
        out.put("publicName", clip(text(n.path("publicName").asText(""), 120), 100));
        out.put("trueName", clip(text(n.path("trueName").asText(""), 80), 40));
        out.put("trueIdentity", clip(text(n.path("trueIdentity").asText(""), 240), 200));
        out.put("role", clip(text(n.path("role").asText(""), 240), 200));
        String regionId = text(n.path("regionId").asText(""), 32);
        out.put("regionId", profile.regionIds().contains(regionId) ? regionId : "");
        out.put("aliases", stringList(n.path("aliases"), 12, 80));
        out.put("gender", clip(text(n.path("gender").asText(""), 40), 20));
        out.put("age", clip(text(n.path("age").asText(""), 40), 20));
        out.put("appearance", clip(text(n.path("appearance").asText(""), 800), 600));
        out.put("persona", clip(text(n.path("persona").asText(""), 5000), 4000));
        out.put("examples", clip(text(n.path("examples").asText(""), 5000), 4000));
        out.put("abilities", stringList(n.path("abilities"), 20, 80));
        out.put("constraints", stringList(n.path("constraints"), 20, 100));
        out.put("coverDocuments", stringList(n.path("coverDocuments"), 12, 80));

        List<Map<String, Object>> items = new ArrayList<>();
        JsonNode itemsNode = n.path("items");
        if (itemsNode.isArray()) {
            for (JsonNode it : itemsNode) {
                if (items.size() >= 20) break;
                String name;
                int count = 1;
                String worldItem = "";
                if (it.isObject()) {
                    name = clip(text(it.path("name").asText(""), 120), 80);
                    count = clampInt(it.path("count").asInt(1), 1, 999);
                    String wi = text(it.path("worldItem").asText(""), 64);
                    if (profile.worldItems().contains(wi)) worldItem = wi;
                } else {
                    name = clip(text(it.asText(""), 120), 80);
                }
                if (name.isBlank()) continue;
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("name", name);
                row.put("count", count);
                row.put("worldItem", worldItem);
                items.add(row);
            }
        }
        out.put("itemsDetailed", items);

        out.put("ultimateGoal", clip(text(n.path("ultimateGoal").asText(""), 600), 500));
        out.put("ultimateWeight", clampWeight(n.path("ultimateWeight"), 100));
        out.put("arcGoal", clip(text(n.path("arcGoal").asText(""), 600), 500));
        out.put("arcWeight", clampWeight(n.path("arcWeight"), 90));
        out.put("currentGoal", clip(text(n.path("currentGoal").asText(""), 600), 500));
        out.put("currentWeight", clampWeight(n.path("currentWeight"), 50));

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("hp", clampInt(n.path("stats").path("hp").asInt(100), 0, 9999));
        stats.put("stability", clampInt(n.path("stats").path("stability").asInt(100), 0, 9999));
        out.put("stats", stats);
        out.put("hp", stats.get("hp"));
        out.put("stability", stats.get("stability"));

        List<Map<String, Object>> secrets = new ArrayList<>();
        JsonNode secNode = n.path("secrets");
        if (secNode.isArray()) {
            for (JsonNode s : secNode) {
                if (secrets.size() >= 5 || !s.isObject()) continue;
                String st = clip(text(s.path("text").asText(""), 400), 300);
                if (st.isBlank()) continue;
                List<String> keywords = stringList(s.path("keywords"), 5, 40);
                List<String> knownBy = new ArrayList<>();
                JsonNode kb = s.path("knownBy");
                if (kb.isArray()) {
                    for (JsonNode k : kb) {
                        String id = text(k.asText(""), 32);
                        if (profile.actorNames().containsKey(id) && !knownBy.contains(id)) knownBy.add(id);
                        if (knownBy.size() >= 12) break;
                    }
                }
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("text", st);
                row.put("keywords", keywords);
                row.put("knownBy", knownBy);
                secrets.add(row);
            }
        }
        out.put("secrets", secrets);

        List<Map<String, Object>> beliefs = new ArrayList<>();
        JsonNode bNode = n.path("beliefs");
        if (bNode.isArray()) {
            for (JsonNode b : bNode) {
                if (beliefs.size() >= 10 || !b.isObject()) continue;
                String bt = clip(text(b.path("text").asText(""), 400), 300);
                if (bt.isBlank()) continue;
                String layer = text(b.path("layer").asText("CURRENT"), 24).toUpperCase(Locale.ROOT);
                if (!List.of("CORE_WORLDVIEW", "CURRENT", "COMMON").contains(layer)) layer = "CURRENT";
                String tv = text(b.path("truthValue").asText("UNKNOWN"), 12).toUpperCase(Locale.ROOT);
                if (!List.of("TRUE", "FALSE", "UNKNOWN").contains(tv)) tv = "UNKNOWN";
                double certainty = b.path("certainty").isNumber() ? b.path("certainty").asDouble() : 0.7;
                if (certainty < 0) certainty = 0;
                if (certainty > 1) certainty = 1;
                boolean falsifiable = !b.has("falsifiable") || b.path("falsifiable").asBoolean(true);
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("text", bt);
                row.put("layer", layer);
                row.put("certainty", certainty);
                row.put("truthValue", tv);
                row.put("source", clip(text(b.path("source").asText(""), 160), 120));
                row.put("falsifiable", falsifiable);
                beliefs.add(row);
            }
        }
        out.put("beliefs", beliefs);

        List<Map<String, Object>> relations = new ArrayList<>();
        JsonNode relNode = n.path("relations");
        if (relNode.isArray()) {
            List<String> attitudes = List.of("neutral", "wary", "friendly", "trusted", "hostile", "afraid", "suspicious", "cooperative");
            for (JsonNode r : relNode) {
                if (relations.size() >= 30 || !r.isObject()) continue;
                String subject = text(r.path("subject").asText(""), 32);
                if (!profile.actorNames().containsKey(subject)) continue;
                String attitude = text(r.path("attitude").asText("neutral"), 24).toLowerCase(Locale.ROOT);
                if (!attitudes.contains(attitude)) attitude = "neutral";
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("subject", subject);
                row.put("knownAs", clip(text(r.path("knownAs").asText(""), 120), 80));
                if (String.valueOf(row.get("knownAs")).isBlank()) row.put("knownAs", profile.actorNames().get(subject));
                row.put("knowsIdentity", r.path("knowsIdentity").asBoolean(false));
                row.put("attitude", attitude);
                row.put("text", clip(text(r.path("text").asText(""), 400), 300));
                row.put("how", clip(text(r.path("how").asText(""), 240), 200));
                relations.add(row);
            }
        }
        out.put("relations", relations);

        out.put("coverName", clip(text(n.path("coverName").asText(""), 140), 100));
        out.put("coverJob", clip(text(n.path("coverJob").asText(""), 200), 150));
        out.put("coverLanguage", clip(text(n.path("coverLanguage").asText(""), 200), 150));
        out.put("coverAppearance", clip(text(n.path("coverAppearance").asText(""), 800), 600));
        return out;
    }

    private List<String> stringList(JsonNode arr, int maxCount, int maxLen) {
        List<String> out = new ArrayList<>();
        if (arr == null || !arr.isArray()) return out;
        for (JsonNode n : arr) {
            String s = clip(text(n == null ? "" : n.asText(""), maxLen + 20), maxLen);
            if (!s.isBlank()) out.add(s);
            if (out.size() >= maxCount) break;
        }
        return out;
    }

    private List<String> stringArray(JsonNode arr) {
        return stringList(arr, 8, 260);
    }

    private static int clampWeight(JsonNode node, int def) {
        if (node == null || !node.isNumber()) return def;
        return clampInt(node.asInt(def), 0, 100);
    }

    private static int clampInt(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static String clip(String s, int max) {
        if (s == null) return "";
        String t = s.trim();
        return t.length() <= max ? t : t.substring(0, max).trim();
    }

    private static String text(Object o, int max) {
        if (o == null) return "";
        String s = String.valueOf(o).trim();
        return s.length() <= max ? s : s.substring(0, max);
    }

    private String writeJson(Object o) {
        try {
            return om.writeValueAsString(o);
        } catch (Exception e) {
            return "{}";
        }
    }
}
