package com.wanxiang.engine.domain.secret;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 秘密暴露记录：本回合哪些角色说漏了哪条秘密、谁听到了。
 * 强类型契约在阶段间传递；toMap/fromMap 仅作为存档 JSON 边界的编解码。
 */
public record SecretExposure(
        int turn,
        int day,
        int hour,
        int minute,
        String secretId,
        String ownerId,
        String secretText,
        List<String> keywords,
        String revealedBy,
        String revealedByName,
        String matched,
        List<String> sources,
        List<String> present,
        List<String> heardBy
) {

    public SecretExposure {
        secretId = asString(secretId);
        ownerId = asString(ownerId);
        secretText = asString(secretText);
        keywords = copyStrings(keywords);
        revealedBy = asString(revealedBy);
        revealedByName = asString(revealedByName);
        matched = matched == null ? null : matched;
        sources = copyStrings(sources);
        present = copyStrings(present);
        heardBy = copyStrings(heardBy);
    }

    public String key() {
        return turn + "|" + secretId + "|" + revealedBy;
    }

    public SecretExposure withMatched(String value) {
        if (matched != null || value == null) return this;
        return new SecretExposure(turn, day, hour, minute, secretId, ownerId, secretText, keywords,
                revealedBy, revealedByName, value, sources, present, heardBy);
    }

    public SecretExposure withSource(String source) {
        if (source == null || source.isBlank() || sources.contains(source)) return this;
        List<String> next = new ArrayList<>(sources);
        next.add(source);
        return new SecretExposure(turn, day, hour, minute, secretId, ownerId, secretText, keywords,
                revealedBy, revealedByName, matched, next, present, heardBy);
    }

    public SecretExposure withHeardBy(List<String> heard) {
        return new SecretExposure(turn, day, hour, minute, secretId, ownerId, secretText, keywords,
                revealedBy, revealedByName, matched, sources, present, heard);
    }

    /** 同一 secretId + revealedBy 的暴露合并：保留首条基础字段，合并来源/在场/听者并补齐 matched。 */
    public SecretExposure merge(SecretExposure other) {
        if (other == null) return this;
        return new SecretExposure(turn, day, hour, minute, secretId, ownerId, secretText, keywords,
                revealedBy, revealedByName,
                matched != null ? matched : other.matched,
                union(sources, other.sources),
                union(present, other.present),
                union(heardBy, other.heardBy));
    }

    public Map<String, Object> toMap() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("turn", turn);
        out.put("day", day);
        out.put("hour", hour);
        out.put("minute", minute);
        out.put("secretId", secretId);
        out.put("ownerId", ownerId);
        out.put("secretText", secretText);
        out.put("keywords", new ArrayList<>(keywords));
        out.put("revealedBy", revealedBy);
        out.put("revealedByName", revealedByName);
        out.put("matched", matched);
        out.put("sources", new ArrayList<>(sources));
        out.put("present", new ArrayList<>(present));
        out.put("heardBy", new ArrayList<>(heardBy));
        return out;
    }

    public static SecretExposure fromMap(Map<?, ?> map) {
        if (map == null) return null;
        return new SecretExposure(
                asInt(map.get("turn")),
                asInt(map.get("day")),
                asInt(map.get("hour")),
                asInt(map.get("minute")),
                asString(map.get("secretId")),
                asString(map.get("ownerId")),
                asString(map.get("secretText")),
                asStringList(map.get("keywords")),
                asString(map.get("revealedBy")),
                asString(map.get("revealedByName")),
                map.get("matched") == null ? null : String.valueOf(map.get("matched")),
                asStringList(map.get("sources")),
                asStringList(map.get("present")),
                asStringList(map.get("heardBy"))
        );
    }

    private static List<String> union(List<String> a, List<String> b) {
        List<String> out = new ArrayList<>(a);
        for (String v : b) if (!out.contains(v)) out.add(v);
        return out;
    }

    private static List<String> copyStrings(List<String> values) {
        if (values == null || values.isEmpty()) return List.of();
        List<String> out = new ArrayList<>(values.size());
        for (String value : values) if (value != null) out.add(value);
        return List.copyOf(out);
    }

    private static List<String> asStringList(Object raw) {
        if (!(raw instanceof Collection<?> c)) return List.of();
        List<String> out = new ArrayList<>(c.size());
        for (Object value : c) if (value != null) out.add(String.valueOf(value));
        return List.copyOf(out);
    }

    private static String asString(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static int asInt(Object value) {
        if (value instanceof Number n) return n.intValue();
        if (value == null) return 0;
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
