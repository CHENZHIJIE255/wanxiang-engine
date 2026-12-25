package com.wanxiang.engine.domain.secret;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 未经证实的秘密指控：玩家说出自己未获授权的秘密关键词时记录。
 * 仅作为近期 claim 上下文，不授予任何角色秘密知识；toMap/fromMap 只负责存档 JSON 编解码。
 */
public record SecretClaim(
        String id,
        int turn,
        String claimantId,
        String claimantName,
        String targetSecretId,
        String targetOwnerId,
        String targetOwnerName,
        String keyword,
        String claimText,
        String status,
        String confidence,
        List<String> present,
        List<String> heardBy,
        Evidence evidence,
        String authenticity
) {

    public SecretClaim {
        id = asString(id);
        claimantId = asString(claimantId);
        claimantName = asString(claimantName);
        targetSecretId = asString(targetSecretId);
        targetOwnerId = asString(targetOwnerId);
        targetOwnerName = asString(targetOwnerName);
        keyword = asString(keyword);
        claimText = asString(claimText);
        status = asString(status);
        confidence = asString(confidence);
        present = copyStrings(present);
        heardBy = copyStrings(heardBy);
        evidence = evidence == null ? Evidence.empty() : evidence;
        authenticity = asString(authenticity);
    }

    public boolean isUnverified() {
        return "unverified".equals(status);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("turn", turn);
        out.put("claimantId", claimantId);
        out.put("claimantName", claimantName);
        out.put("targetSecretId", targetSecretId);
        out.put("targetOwnerId", targetOwnerId);
        out.put("targetOwnerName", targetOwnerName);
        out.put("keyword", keyword);
        out.put("claimText", claimText);
        out.put("status", status);
        out.put("confidence", confidence);
        out.put("present", new ArrayList<>(present));
        out.put("heardBy", new ArrayList<>(heardBy));
        out.put("evidence", evidence.toMap());
        out.put("authenticity", authenticity);
        return out;
    }

    public static SecretClaim fromMap(Map<?, ?> map) {
        if (map == null) return null;
        return new SecretClaim(
                asString(map.get("id")),
                asInt(map.get("turn")),
                asString(map.get("claimantId")),
                asString(map.get("claimantName")),
                asString(map.get("targetSecretId")),
                asString(map.get("targetOwnerId")),
                asString(map.get("targetOwnerName")),
                asString(map.get("keyword")),
                asString(map.get("claimText")),
                asString(map.get("status")),
                asString(map.get("confidence")),
                asStringList(map.get("present")),
                asStringList(map.get("heardBy")),
                Evidence.fromMap(map.get("evidence") instanceof Map<?, ?> m ? m : null, asString(map.get("claimText"))),
                asString(map.get("authenticity"))
        );
    }

    public record Evidence(String type, String source, String summary, boolean verified, boolean verifiable) {

        public Evidence {
            type = asString(type);
            source = asString(source);
            summary = asString(summary);
        }

        static Evidence empty() {
            return new Evidence("testimony", "claimant_statement", "", false, false);
        }

        public Map<String, Object> toMap() {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("type", type);
            out.put("source", source);
            out.put("summary", summary);
            out.put("verified", verified);
            out.put("verifiable", verifiable);
            return out;
        }

        public static Evidence fromMap(Map<?, ?> map, String fallbackSummary) {
            if (map == null) return new Evidence("testimony", "claimant_statement", fallbackSummary, false, false);
            return new Evidence(
                    asString(map.get("type")),
                    asString(map.get("source")),
                    map.get("summary") == null ? fallbackSummary : asString(map.get("summary")),
                    asBoolean(map.get("verified")),
                    asBoolean(map.get("verifiable"))
            );
        }

        private static boolean asBoolean(Object value) {
            if (value instanceof Boolean b) return b;
            return value != null && Boolean.parseBoolean(String.valueOf(value));
        }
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
