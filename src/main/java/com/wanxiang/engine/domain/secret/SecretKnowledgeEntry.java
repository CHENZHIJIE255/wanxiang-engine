package com.wanxiang.engine.domain.secret;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 角色级秘密知识账本条目（secretKnowledgeLog）。
 * 主数据源是 append-only 记录；toMap/fromMap 只负责存档 JSON 边界的编解码。
 */
public record SecretKnowledgeEntry(
        int turn,
        int day,
        int hour,
        int minute,
        String secretId,
        String ownerId,
        String source,
        List<String> sources,
        String revealedBy,
        String matched,
        String how,
        String eventId,
        String confidence
) {

    public SecretKnowledgeEntry {
        secretId = asString(secretId);
        ownerId = asString(ownerId);
        source = asString(source);
        sources = copyStrings(sources);
        revealedBy = nullableString(revealedBy);
        matched = nullableString(matched);
        how = asString(how);
        eventId = nullableString(eventId);
        confidence = asString(confidence);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("turn", turn);
        out.put("day", day);
        out.put("hour", hour);
        out.put("minute", minute);
        out.put("secretId", secretId);
        out.put("ownerId", ownerId);
        out.put("source", source);
        out.put("sources", new ArrayList<>(sources));
        out.put("revealedBy", revealedBy);
        out.put("matched", matched);
        out.put("how", how);
        out.put("eventId", eventId);
        out.put("confidence", confidence);
        return out;
    }

    public static SecretKnowledgeEntry fromMap(Map<?, ?> map) {
        if (map == null) return null;
        return new SecretKnowledgeEntry(
                asInt(map.get("turn")),
                asInt(map.get("day")),
                asInt(map.get("hour")),
                asInt(map.get("minute")),
                asString(map.get("secretId")),
                asString(map.get("ownerId")),
                asString(map.get("source")),
                asStringList(map.get("sources")),
                nullableString(map.get("revealedBy")),
                nullableString(map.get("matched")),
                asString(map.get("how")),
                nullableString(map.get("eventId")),
                asString(map.get("confidence"))
        );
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

    private static String nullableString(Object value) {
        if (value == null) return null;
        String text = String.valueOf(value);
        return text.isBlank() ? null : text;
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
