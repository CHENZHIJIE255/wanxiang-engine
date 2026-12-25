package com.wanxiang.engine.service.scenario;

import com.wanxiang.engine.scenario.Extensible;
import com.wanxiang.engine.scenario.ValidationCode;
import com.wanxiang.engine.scenario.ScenarioFileLimits;
import com.wanxiang.engine.scenario.ValidationIssue;
import com.wanxiang.engine.scenario.ValidationResult;
import com.wanxiang.engine.service.store.FileStore;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;

/** 剧本结构化校验共享的常量、路径检查、错误收集器与跨校验器结果载体。 */
@Slf4j
final class ScenarioValidationSupport {

    static final int ID_MAX = 16;
    static final int NAME_MAX = 64;
    static final int FACT_TEXT_MAX = 1024;
    static final int CLUE_TEXT_MAX = 512;
    private static final Pattern ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,16}$");

    private ScenarioValidationSupport() {}

    static void ext(Collector c, String path, Extensible bean) {
        if (bean == null) return;
        for (String key : bean.getUnknownFields().keySet()) {
            c.issue(ValidationCode.UNKNOWN_FIELD, path, key, path + " has unknown field: " + key);
        }
    }

    static void checkRelativeFile(FileStore fileStore, Path root, String rel, String label, String path, String field, Collector c) {
        if (rel == null || rel.isBlank()) return;
        Path base = root.toAbsolutePath().normalize();
        Path p = base.resolve(rel).normalize();
        if (!p.startsWith(base)) {
            c.issue(ValidationCode.PATH_ESCAPE, path, field, label + " path escapes the scenario root: " + rel);
            return;
        }
        if (!fileStore.isRegularFile(p)) {
            c.issue(ValidationCode.MISSING_FILE, path, field, label + " points to a missing file: " + rel);
            return;
        }
        try {
            long size = fileStore.size(p);
            if (size > ScenarioFileLimits.MAX_TEXT_BYTES) {
                c.issue(ValidationCode.FILE_TOO_LARGE, path, field,
                        label + " exceeds " + ScenarioFileLimits.MAX_TEXT_BYTES + " bytes limit (" + size + " bytes): " + rel);
            }
        } catch (Exception ignored) {
            log.debug("校验读取文档大小失败：{}（{}）", rel, ignored.getMessage());
        }
    }

    static void checkDocMap(FileStore fileStore, Path root, Map<String, String> map, String label, Collector c) {
        if (map == null) return;
        map.forEach((k, rel) -> checkRelativeFile(fileStore, root, rel, label + "." + k, "world/world.json", label + "." + k, c));
    }

    static void checkId(String id, String label, String path, String field, Collector c) {
        if (id == null) return;
        if (id.length() > ID_MAX) {
            c.issue(ValidationCode.ID_TOO_LONG, path, field, label + " ID exceeds " + ID_MAX + " characters: " + id);
        } else if (!ID_PATTERN.matcher(id).matches()) {
            c.issue(ValidationCode.INVALID_ID, path, field,
                    label + " ID must contain only letters, digits, '_' or '-' (max " + ID_MAX + " chars): " + id);
        }
    }

    static void checkEnum(String value, List<String> allowed, String label, String path, String field, Collector c) {
        String v = value == null || value.isBlank() ? allowed.get(0) : value;
        if (!allowed.contains(v)) c.issue(ValidationCode.INVALID_ENUM, path, field, label + " is invalid: " + value);
    }

    static String trim(String s) { return s == null ? "" : s.trim(); }
    static String nz(String s) { return s == null ? "" : s; }

    static class CharacterInfo {
        final Set<String> ids = new LinkedHashSet<>();
        final Map<String, String> controls = new HashMap<>();
        final Map<String, Set<String>> knownBy = new LinkedHashMap<>();
        final Map<String, String> relationSubjects = new LinkedHashMap<>();
    }

    /** 收集 error/warning，保持输出顺序 */
    static final class Collector {
        private final List<ValidationIssue> errors = new ArrayList<>();
        private final List<ValidationIssue> warnings = new ArrayList<>();

        void issue(ValidationCode code, String path, String field, String message) {
            if (code == null || code == ValidationCode.NONE) {
                throw new IllegalArgumentException("Validation code is required");
            }
            if (code.isWarning()) {
                warnings.add(ValidationIssue.warning(code.code(), path, field, message));
            } else {
                errors.add(ValidationIssue.error(code.code(), path, field, message));
            }
        }

        ValidationResult result() {
            return new ValidationResult(errors, warnings);
        }
    }
}
