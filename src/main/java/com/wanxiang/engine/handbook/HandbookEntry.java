package com.wanxiang.engine.handbook;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 引擎百科词条：解释字段用途、运行时后果、限制与相关校验错误。
 * 字段/错误码等结构化元数据与双语正文放在 handbook/*.json 资源中，稳定 ID 供 AI 按需查询。
 */
@JsonIgnoreProperties(ignoreUnknown = false)
public record HandbookEntry(
        String id,
        String category,
        Map<String, String> title,
        Map<String, String> summary,
        Map<String, String> body,
        String owner,
        String field,
        String scope,
        String writeStage,
        String type,
        Requirement requirement,
        String severity,
        Map<String, List<String>> limits,
        Map<String, List<String>> consequences,
        List<String> related,
        List<String> errorCodes,
        List<String> aliases,
        List<String> audience
) {

    public HandbookEntry {
        title = copyMap(title);
        summary = copyMap(summary);
        body = copyMap(body);
        limits = copyListMap(limits);
        consequences = copyListMap(consequences);
        related = related == null ? List.of() : List.copyOf(related);
        errorCodes = errorCodes == null ? List.of() : List.copyOf(errorCodes);
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
        audience = audience == null ? List.of() : List.copyOf(audience);
    }

    public String title(String locale) {
        return localized(title, locale);
    }

    public String summary(String locale) {
        return localized(summary, locale);
    }

    public String body(String locale) {
        return localized(body, locale);
    }

    public List<String> limits(String locale) {
        return localizedList(limits, locale);
    }

    public List<String> consequences(String locale) {
        return localizedList(consequences, locale);
    }

    /** 字段完整路径：owner.field（非字段类词条返回 null） */
    public String fieldPath() {
        if (owner == null || owner.isBlank() || field == null || field.isBlank()) return null;
        return owner + "." + field;
    }

    public boolean isField() {
        return "field".equals(category);
    }

    public static String normalizeLocale(String locale) {
        if (locale == null) return "zh-CN";
        String l = locale.trim().toLowerCase();
        return l.startsWith("en") ? "en" : "zh-CN";
    }

    private static String localized(Map<String, String> map, String locale) {
        if (map == null || map.isEmpty()) return "";
        String lang = normalizeLocale(locale);
        String value = map.get(lang);
        if (value == null) value = map.get("en");
        if (value == null) value = map.get("zh-CN");
        return value == null ? "" : value;
    }

    private static List<String> localizedList(Map<String, List<String>> map, String locale) {
        if (map == null || map.isEmpty()) return List.of();
        String lang = normalizeLocale(locale);
        List<String> value = map.get(lang);
        if (value == null) value = map.get("en");
        if (value == null) value = map.get("zh-CN");
        return value == null ? List.of() : value;
    }

    private static Map<String, String> copyMap(Map<String, String> source) {
        return source == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(source));
    }

    private static Map<String, List<String>> copyListMap(Map<String, List<String>> source) {
        if (source == null) return Map.of();
        Map<String, List<String>> copy = new LinkedHashMap<>();
        source.forEach((key, value) -> copy.put(key, value == null ? List.of() : List.copyOf(value)));
        return Collections.unmodifiableMap(copy);
    }
}
