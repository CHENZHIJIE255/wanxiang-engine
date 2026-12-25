package com.wanxiang.engine.editor.tools;

import com.wanxiang.engine.editor.draft.DraftMeta;
import com.wanxiang.engine.editor.draft.DraftService;
import com.wanxiang.engine.editor.protocol.ToolOutcome;
import com.wanxiang.engine.handbook.EngineHandbook;
import com.wanxiang.engine.handbook.HandbookEntry;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** 编辑器 Agent 只读引擎百科工具：按目录/关键词/词条/字段查询字段契约、运行时后果与校验错误说明。 */
@Slf4j
final class EditorHandbookToolHandler {

    private static final List<String> CATEGORY_ORDER = List.of(
            "concept", "pipeline", "secret", "rule", "constraint", "field", "error");

    private final DraftService draftService;
    private final EngineHandbook handbook;

    EditorHandbookToolHandler(DraftService draftService, EngineHandbook handbook) {
        this.draftService = draftService;
        this.handbook = handbook == null ? EngineHandbook.getInstance() : handbook;
    }

    ToolOutcome toolEngineIndex(String draftId, Map<String, Object> args) {
        String locale = locale(draftId, args);
        String category = normalizeCategory(EditorArgUtils.arg(args, "category", "type", "section").trim());
        if (category != null && !category.isEmpty() && !handbook.categoryCounts().containsKey(category)) {
            return ToolOutcome.fail("INVALID_CATEGORY", "Unknown category: " + category, categoryHint());
        }
        String query = EditorArgUtils.arg(args, "query", "q", "filter").trim();
        String audience = EditorArgUtils.arg(args, "audience").trim();
        int limit = Math.max(1, Math.min(300, EditorArgUtils.intArg(args, "limit", "maxEntries", 80)));

        List<HandbookEntry> matched = new ArrayList<>();
        if (!query.isBlank()) {
            matched.addAll(handbook.search(query, category, audience, 300));
        } else {
            for (HandbookEntry entry : handbook.all()) {
                if (category != null && !category.isEmpty() && !category.equals(entry.category())) continue;
                if (!audience.isBlank() && entry.audience().stream().noneMatch(a -> a.equalsIgnoreCase(audience))) continue;
                matched.add(entry);
            }
        }
        StringBuilder sb = new StringBuilder();
        sb.append("ENGINE HANDBOOK INDEX — total=").append(handbook.size())
                .append(", matching=").append(matched.size());
        if (!query.isBlank()) sb.append(", query=\"").append(query).append("\"");
        sb.append("\n");
        sb.append("categories: ");
        List<String> counts = new ArrayList<>();
        for (String cat : orderedCategories(handbook.categoryCounts().keySet())) {
            counts.add(cat + "=" + handbook.categoryCounts().getOrDefault(cat, 0));
        }
        sb.append(String.join(", ", counts)).append("\n");
        sb.append("Use engine_doc {\"id\":\"...\"} for full details; engine_search {\"query\":\"...\"}; describe_field {\"field\":\"...\"}.\n");
        if (matched.isEmpty()) {
            sb.append("(no matching entries)");
            return ToolOutcome.ok(EditorArgUtils.truncate(sb.toString(), 18000));
        }
        Map<String, List<HandbookEntry>> grouped = new LinkedHashMap<>();
        for (String cat : orderedCategories(handbook.categoryCounts().keySet())) grouped.put(cat, new ArrayList<>());
        for (HandbookEntry entry : matched) grouped.computeIfAbsent(entry.category(), k -> new ArrayList<>()).add(entry);
        int shown = 0;
        for (Map.Entry<String, List<HandbookEntry>> group : grouped.entrySet()) {
            if (group.getValue().isEmpty()) continue;
            sb.append("[").append(group.getKey()).append("] (").append(group.getValue().size()).append(")\n");
            for (HandbookEntry entry : group.getValue()) {
                if (shown >= limit) break;
                sb.append("- ").append(entry.id()).append(" — ").append(entry.title(locale));
                String summary = oneLine(entry.summary(locale));
                if (!summary.isBlank()) sb.append(": ").append(EditorArgUtils.truncate(summary, 110));
                sb.append("\n");
                shown++;
            }
            if (shown >= limit) break;
        }
        if (matched.size() > shown) {
            sb.append("… showing ").append(shown).append(" of ").append(matched.size())
                    .append("; narrow with category/query or raise limit.\n");
        }
        return ToolOutcome.ok(EditorArgUtils.truncate(sb.toString(), 18000));
    }

    ToolOutcome toolEngineSearch(String draftId, Map<String, Object> args) {
        String query = EditorArgUtils.arg(args, "query", "q", "keywords", "pattern").trim();
        if (query.isEmpty()) {
            return ToolOutcome.fail("MISSING_ARGUMENT", "query is required",
                    "Provide keywords (field name, error code, runtime concept) or call engine_index first.");
        }
        String locale = locale(draftId, args);
        String category = normalizeCategory(EditorArgUtils.arg(args, "category", "type").trim());
        if (category != null && !category.isEmpty() && !handbook.categoryCounts().containsKey(category)) {
            return ToolOutcome.fail("INVALID_CATEGORY", "Unknown category: " + category, categoryHint());
        }
        String audience = EditorArgUtils.arg(args, "audience").trim();
        int limit = Math.max(1, Math.min(40, EditorArgUtils.intArg(args, "limit", "maxResults", 10)));
        List<HandbookEntry> hits = handbook.search(query, category, audience, limit);
        if (hits.isEmpty()) {
            return ToolOutcome.ok("No handbook entries matched \"" + query + "\"." + categoryHint()
                    + " You can also call engine_index without query to browse categories.");
        }
        StringBuilder sb = new StringBuilder();
        sb.append("ENGINE HANDBOOK SEARCH — query=\"").append(query).append("\", hits=").append(hits.size()).append("\n");
        for (HandbookEntry entry : hits) {
            sb.append("\n[").append(entry.id()).append("] (").append(entry.category()).append(") ").append(entry.title(locale)).append("\n");
            String summary = oneLine(entry.summary(locale));
            if (!summary.isBlank()) sb.append("  ").append(EditorArgUtils.truncate(summary, 320)).append("\n");
            if (entry.isField()) {
                sb.append("  field: ").append(entry.fieldPath())
                        .append(" | scope: ").append(nullToDash(entry.scope()))
                        .append(" | stage: ").append(nullToDash(entry.writeStage()))
                        .append(" | type: ").append(nullToDash(entry.type()))
                        .append(" | requirement: ").append(entry.requirement() == null ? "-" : entry.requirement().name().toLowerCase(Locale.ROOT))
                        .append("\n");
                if (!entry.allowedValues().isEmpty()) {
                    sb.append("  allowedValues: ").append(String.join(", ", entry.allowedValues())).append("\n");
                }
            } else if (entry.severity() != null && !entry.severity().isBlank()) {
                sb.append("  severity: ").append(entry.severity()).append("\n");
            }
            List<String> consequences = entry.consequences(locale);
            if (!consequences.isEmpty()) {
                sb.append("  consequences: ").append(EditorArgUtils.truncate(oneLine(String.join("; ", consequences)), 260)).append("\n");
            }
            if (!entry.related().isEmpty()) {
                sb.append("  related: ").append(String.join(", ", entry.related().subList(0, Math.min(4, entry.related().size())))).append("\n");
            }
        }
        sb.append("\nUse engine_doc {\"id\":\"<id>\"} for the full entry.");
        return ToolOutcome.ok(EditorArgUtils.truncate(sb.toString(), 16000));
    }

    ToolOutcome toolEngineDoc(String draftId, Map<String, Object> args) {
        String raw = EditorArgUtils.arg(args, "id", "doc", "docId", "doc_id", "entry").trim();
        if (raw.isEmpty()) {
            return ToolOutcome.fail("MISSING_ARGUMENT", "id is required",
                    "Use engine_index or engine_search to find a handbook entry id (e.g. fields.scenario.playerId, errors.unknown_field).");
        }
        String locale = locale(draftId, args);
        HandbookEntry entry = resolveEntry(raw);
        if (entry == null) {
            List<HandbookEntry> candidates = handbook.findFields(raw);
            if (candidates.size() > 1) {
                StringBuilder sb = new StringBuilder("Multiple fields match \"" + raw + "\"; qualify the path or use describe_field:\n");
                for (HandbookEntry c : candidates.subList(0, Math.min(15, candidates.size()))) {
                    sb.append("- ").append(c.id()).append(" (").append(c.fieldPath()).append(")\n");
                }
                return ToolOutcome.fail("AMBIGUOUS_ID", sb.toString().trim(),
                        "Call describe_field {\"field\":\"" + raw + "\"} or pass a full path such as " + candidates.get(0).fieldPath() + ".");
            }
            if (candidates.size() == 1) {
                entry = candidates.get(0);
            }
        }
        if (entry == null) {
            List<HandbookEntry> suggestions = handbook.search(raw, null, null, 5);
            StringBuilder msg = new StringBuilder("Handbook entry not found: ").append(raw);
            if (!suggestions.isEmpty()) {
                msg.append(". Similar: ");
                List<String> ids = suggestions.stream().map(HandbookEntry::id).toList();
                msg.append(String.join(", ", ids));
            }
            return ToolOutcome.fail("ENTRY_NOT_FOUND", msg.toString(),
                    "Use engine_index or engine_search to find a valid entry id. Error codes can be passed bare or as errors.<code>.");
        }
        return ToolOutcome.ok(formatEntry(entry, locale));
    }

    ToolOutcome toolDescribeField(String draftId, Map<String, Object> args) {
        String field = EditorArgUtils.arg(args, "field", "path", "name", "query").trim();
        if (field.isEmpty()) {
            return ToolOutcome.fail("MISSING_ARGUMENT", "field is required",
                    "Pass a field path or name such as scenario.entry.location, lockedUntil, or world.facts.");
        }
        String owner = EditorArgUtils.arg(args, "owner", "scope", "table").trim();
        String locale = locale(draftId, args);
        String query = field;
        if (!owner.isBlank() && !field.startsWith(owner + ".") && !field.startsWith("fields.")) {
            query = owner + "." + field;
        }
        List<HandbookEntry> matches = handbook.findFields(query);
        if (matches.isEmpty() && !owner.isBlank() && !query.equals(field)) {
            matches = handbook.findFields(field);
        }
        if (matches.isEmpty()) {
            List<HandbookEntry> similar = handbook.search(field, "field", null, 5);
            StringBuilder msg = new StringBuilder("No field contract found for: ").append(field);
            if (!owner.isBlank()) msg.append(" (owner=").append(owner).append(")");
            if (!similar.isEmpty()) {
                msg.append(". Similar fields: ");
                msg.append(String.join(", ", similar.stream().map(HandbookEntry::fieldPath).toList()));
            }
            return ToolOutcome.fail("FIELD_NOT_FOUND", msg.toString(),
                    "Call engine_index {\"category\":\"fields\"} to list field paths, or engine_search with keywords.");
        }
        if (matches.size() > 1) {
            StringBuilder sb = new StringBuilder("Multiple fields match \"").append(field).append("\"; pass a qualified path/owner:\n");
            for (HandbookEntry entry : matches.subList(0, Math.min(25, matches.size()))) {
                sb.append("- ").append(entry.id()).append(" (").append(entry.fieldPath()).append(") — ")
                        .append(EditorArgUtils.truncate(oneLine(entry.summary(locale)), 120)).append("\n");
            }
            if (matches.size() > 25) sb.append("… ").append(matches.size() - 25).append(" more fields\n");
            return ToolOutcome.fail("AMBIGUOUS_FIELD", sb.toString().trim(),
                    "Pass {\"field\":\"<owner>.<field>\"} (for example scenario.name or world.region.name).");
        }
        HandbookEntry entry = matches.get(0);
        StringBuilder out = new StringBuilder(formatEntry(entry, locale));
        out.append("\nField summary: ").append(entry.fieldPath())
                .append(" | requirement=").append(entry.requirement() == null ? "-" : entry.requirement().name().toLowerCase(Locale.ROOT))
                .append(" | type=").append(nullToDash(entry.type()))
                .append(" | stage=").append(nullToDash(entry.writeStage()));
        return ToolOutcome.ok(EditorArgUtils.truncate(out.toString(), 16000));
    }

    private HandbookEntry resolveEntry(String raw) {
        return handbook.byId(raw)
                .or(() -> handbook.forErrorCode(raw))
                .orElse(null);
    }

    private String formatEntry(HandbookEntry entry, String locale) {
        StringBuilder sb = new StringBuilder();
        sb.append("id: ").append(entry.id()).append("\n");
        sb.append("category: ").append(nullToDash(entry.category())).append("\n");
        sb.append("title: ").append(entry.title(locale)).append("\n");
        if (entry.isField()) {
            sb.append("owner: ").append(nullToDash(entry.owner()))
                    .append(" | field: ").append(nullToDash(entry.field()))
                    .append(" | path: ").append(nullToDash(entry.fieldPath())).append("\n");
            sb.append("scope: ").append(nullToDash(entry.scope()))
                    .append(" | stage: ").append(nullToDash(entry.writeStage()))
                    .append(" | type: ").append(nullToDash(entry.type()))
                    .append(" | requirement: ").append(entry.requirement() == null ? "-" : entry.requirement().name().toLowerCase(Locale.ROOT))
                    .append("\n");
            if (!entry.allowedValues().isEmpty()) {
                sb.append("allowedValues: ").append(String.join(", ", entry.allowedValues())).append("\n");
            }
        } else {
            if (entry.scope() != null && !entry.scope().isBlank()) sb.append("scope: ").append(entry.scope()).append("\n");
            if (entry.severity() != null && !entry.severity().isBlank()) sb.append("severity: ").append(entry.severity()).append("\n");
        }
        String summary = entry.summary(locale);
        if (!summary.isBlank()) sb.append("summary: ").append(summary).append("\n");
        String body = entry.body(locale);
        if (!body.isBlank()) sb.append("body: ").append(body).append("\n");
        appendList(sb, "limits", entry.limits(locale));
        appendList(sb, "consequences", entry.consequences(locale));
        if (!entry.related().isEmpty()) sb.append("related: ").append(String.join(", ", entry.related())).append("\n");
        if (!entry.errorCodes().isEmpty()) sb.append("errorCodes: ").append(String.join(", ", entry.errorCodes())).append("\n");
        if (!entry.aliases().isEmpty()) sb.append("aliases: ").append(String.join(", ", entry.aliases())).append("\n");
        if (!entry.audience().isEmpty()) sb.append("audience: ").append(String.join(", ", entry.audience())).append("\n");
        if (!entry.related().isEmpty()) {
            sb.append("next: engine_doc {\"id\":\"<related-id>\"} for related entries.");
        }
        return sb.toString().stripTrailing();
    }

    private static void appendList(StringBuilder sb, String label, List<String> values) {
        if (values == null || values.isEmpty()) return;
        sb.append(label).append(":\n");
        for (String value : values) {
            if (value == null || value.isBlank()) continue;
            sb.append("- ").append(value).append("\n");
        }
    }

    private String locale(String draftId, Map<String, Object> args) {
        String explicit = EditorArgUtils.arg(args, "locale", "language", "lang").trim();
        if (!explicit.isBlank()) return explicit;
        try {
            DraftMeta meta = draftService.readMeta(draftId);
            if (meta != null && meta.getLanguage() != null && !meta.getLanguage().isBlank()) {
                return meta.getLanguage();
            }
        } catch (Exception e) {
            log.debug("读取草稿语言失败，使用默认百科语言：{}", e.getMessage());
        }
        return "zh-CN";
    }

    private static String normalizeCategory(String raw) {
        if (raw == null) return "";
        String c = raw.trim().toLowerCase(Locale.ROOT);
        if (c.isEmpty()) return "";
        return switch (c) {
            case "fields", "field" -> "field";
            case "errors", "error", "validation" -> "error";
            case "constraints", "constraint" -> "constraint";
            case "concepts", "concept" -> "concept";
            case "pipelines", "pipeline" -> "pipeline";
            case "secrets", "secret" -> "secret";
            case "rules", "rule" -> "rule";
            default -> c;
        };
    }

    private static List<String> orderedCategories(Set<String> present) {
        LinkedHashSet<String> ordered = new LinkedHashSet<>();
        for (String c : CATEGORY_ORDER) if (present.contains(c)) ordered.add(c);
        for (String c : present) if (!ordered.contains(c)) ordered.add(c);
        return new ArrayList<>(ordered);
    }

    private static String categoryHint() {
        return "Available categories: concept, pipeline, secret, rule, constraint, field, error.";
    }

    private static String oneLine(String text) {
        return text == null ? "" : text.replaceAll("\\s+", " ").trim();
    }

    private static String nullToDash(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }
}
