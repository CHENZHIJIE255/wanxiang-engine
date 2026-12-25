package com.wanxiang.engine.editor.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.editor.draft.DraftService;
import com.wanxiang.engine.editor.protocol.ToolOutcome;
import com.wanxiang.engine.handbook.EngineHandbook;
import com.wanxiang.engine.handbook.HandbookEntry;
import com.wanxiang.engine.scenario.ValidationIssue;
import com.wanxiang.engine.scenario.ValidationResult;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** 编辑器 Agent 校验类工具与错误行号定位。 */
final class EditorValidateToolHandler {

    private final DraftService draftService;
    private final ObjectMapper om;
    private final EngineHandbook handbook;

    EditorValidateToolHandler(DraftService draftService, ObjectMapper om) {
        this(draftService, om, EngineHandbook.getInstance());
    }

    EditorValidateToolHandler(DraftService draftService, ObjectMapper om, EngineHandbook handbook) {
        this.draftService = draftService;
        this.om = om;
        this.handbook = handbook == null ? EngineHandbook.getInstance() : handbook;
    }

    ToolOutcome toolValidate(String draftId, Map<String, Object> args) {
        ValidationResult result = draftService.validate(draftId);
        String scope = EditorArgUtils.arg(args, "scope", "path").trim().replace('\\', '/');
        while (scope.startsWith("./")) scope = scope.substring(2);
        boolean summaryOnly = EditorArgUtils.boolArg(args, "summaryOnly", "summary_only");
        boolean levels = EditorArgUtils.boolArg(args, "levels", "withLevels", "with_levels");
        int maxErrors = Math.max(1, Math.min(200, EditorArgUtils.intArg(args, "maxErrors", "max_errors", 60)));
        int maxWarnings = Math.max(1, Math.min(100, EditorArgUtils.intArg(args, "maxWarnings", "max_warnings", 40)));
        List<ValidationIssue> errors = new ArrayList<>();
        for (ValidationIssue i : result.getErrors()) if (scopeMatches(i.path(), scope)) errors.add(i);
        List<ValidationIssue> warnings = new ArrayList<>();
        for (ValidationIssue i : result.getWarnings()) if (scopeMatches(i.path(), scope)) warnings.add(i);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("valid", result.isValid());
        out.put("errorCount", errors.size());
        out.put("warningCount", warnings.size());
        if (!scope.isBlank()) {
            out.put("scope", scope);
            out.put("totalErrorCount", result.getErrorCount());
            out.put("totalWarningCount", result.getWarningCount());
        }
        if (summaryOnly) {
            out.put("errorCodes", codeHistogram(errors));
            out.put("warningCodes", codeHistogram(warnings));
            if (levels) out.put("warningLevelCounts", warningLevelCounts(warnings));
            return ToolOutcome.ok(EditorToolSupport.toJsonSafe(om, out));
        }
        Map<String, Map<String, Integer>> lineCache = new LinkedHashMap<>();
        out.put("errors", issueList(draftId, errors, maxErrors, lineCache, null));
        if (levels) {
            List<ValidationIssue> blocking = new ArrayList<>();
            List<ValidationIssue> advisory = new ArrayList<>();
            for (ValidationIssue i : warnings) {
                if ("blocking".equals(warningLevel(i.code()))) blocking.add(i);
                else advisory.add(i);
            }
            out.put("warningLevelCounts", Map.of("blocking", blocking.size(), "advisory", advisory.size()));
            out.put("blockingWarnings", issueList(draftId, blocking, maxWarnings, lineCache, "blocking"));
            out.put("advisoryWarnings", issueList(draftId, advisory, maxWarnings, lineCache, "advisory"));
            if (blocking.size() > maxWarnings || advisory.size() > maxWarnings) {
                out.put("note", "Warning lists truncated; use scope/summaryOnly, then validate again.");
            }
        } else {
            out.put("warnings", issueList(draftId, warnings, maxWarnings, lineCache, null));
            if (errors.size() > maxErrors || warnings.size() > maxWarnings) {
                out.put("note", "Lists truncated; fix listed issues or use scope/summaryOnly, then validate again.");
            }
        }
        if (errors.size() > maxErrors) {
            out.put("note", "Error list truncated; use scope to focus or fix listed issues and validate again.");
        }
        if (!errors.isEmpty() || !warnings.isEmpty()) {
            out.put("handbookHint", "Each issue includes handbook/relatedDocs ids; call engine_doc with the handbook id (e.g. errors.<code>) for meaning and fix.");
        }
        return ToolOutcome.ok(EditorToolSupport.toJsonSafe(om, out));
    }


    private static final Set<String> BLOCKING_WARNING_CODES = Set.of(
            "character_secrets_missing", "arc_endings_missing", "arc_threats_missing",
            "faction_common_knowledge_missing", "region_common_knowledge_missing",
            "world_doc_missing");

    private static String warningLevel(String code) {
        return code != null && BLOCKING_WARNING_CODES.contains(code) ? "blocking" : "advisory";
    }

    private static Map<String, Integer> warningLevelCounts(List<ValidationIssue> warnings) {
        int blocking = 0;
        int advisory = 0;
        for (ValidationIssue i : warnings) {
            if ("blocking".equals(warningLevel(i.code()))) blocking++;
            else advisory++;
        }
        Map<String, Integer> out = new LinkedHashMap<>();
        out.put("blocking", blocking);
        out.put("advisory", advisory);
        return out;
    }

    private Map<String, Integer> codeHistogram(List<ValidationIssue> issues) {
        Map<String, Integer> hist = new TreeMap<>();
        for (ValidationIssue i : issues) hist.merge(i.code() == null ? "" : i.code(), 1, Integer::sum);
        return hist;
    }

    private static boolean scopeMatches(String path, String scope) {
        if (scope == null || scope.isBlank()) return true;
        String p = path == null ? "" : path.replace('\\', '/');
        String s = scope.endsWith("/") ? scope.substring(0, scope.length() - 1) : scope;
        return p.equals(s) || p.startsWith(s + "/");
    }

    private List<Map<String, Object>> issueList(String draftId, List<ValidationIssue> issues, int limit,
                                                Map<String, Map<String, Integer>> lineCache, String level) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < issues.size() && i < limit; i++) {
            ValidationIssue issue = issues.get(i);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", issue.code());
            m.put("path", issue.path());
            m.put("field", issue.field());
            Integer line = locateIssueLine(draftId, issue, lineCache);
            if (line != null && line > 0) {
                m.put("line", line);
                m.put("location", issue.path() + ":" + line);
            } else {
                m.put("location", issue.path());
            }
            if (level != null) m.put("level", level);
            m.put("message", issue.message());
            HandbookEntry entry = handbook.forErrorCode(issue.code()).orElse(null);
            if (entry != null) {
                m.put("handbook", entry.id());
                if (!entry.related().isEmpty()) {
                    m.put("relatedDocs", entry.related().subList(0, Math.min(4, entry.related().size())));
                }
            }
            out.add(m);
        }
        return out;
    }

    private Integer locateIssueLine(String draftId, ValidationIssue issue, Map<String, Map<String, Integer>> cache) {
        String path = issue.path() == null ? "" : issue.path().trim();
        if (path.isBlank()) return null;
        String content = null;
        String cacheKey = path;
        String lower = path.toLowerCase(Locale.ROOT);
        try {
            if (lower.endsWith(".json")) {
                Map<String, Integer> lines = cache.get(cacheKey);
                if (lines == null) {
                    lines = new LinkedHashMap<>();
                    Map<String, Object> r = draftService.readFile(draftId, path);
                    if (Boolean.TRUE.equals(r.get("exists"))) {
                        content = String.valueOf(r.get("content"));
                        lines = EditorValidationLocator.jsonLineMap(om, content);
                    }
                    cache.put(cacheKey, lines);
                }
                String pointer = EditorValidationLocator.fieldToPointer(issue.field());
                if (!pointer.isEmpty() && lines.containsKey(pointer)) return lines.get(pointer);
                // 回退：字段路径可能被精简或数组元素歧义，按最后一段 key 搜索
                if (content == null) {
                    Map<String, Object> r = draftService.readFile(draftId, path);
                    if (!Boolean.TRUE.equals(r.get("exists"))) return null;
                    content = String.valueOf(r.get("content"));
                }
            } else if (lower.endsWith(".jsonl") || lower.endsWith(".md") || lower.endsWith(".txt")) {
                Map<String, Object> r = draftService.readFile(draftId, path);
                if (!Boolean.TRUE.equals(r.get("exists"))) return null;
                content = String.valueOf(r.get("content"));
            }
        } catch (Exception ignored) {
            // best-effort：读取失败时继续返回原始校验结果
        }
        if (content == null) return null;
        String leaf = EditorValidationLocator.leafFieldName(issue.field());
        if (leaf.isBlank()) return null;
        String[] lines = content.split("\\r?\\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].contains(leaf)) return i + 1;
        }
        return null;
    }

}
