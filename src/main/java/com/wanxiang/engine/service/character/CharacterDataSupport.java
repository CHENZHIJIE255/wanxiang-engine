package com.wanxiang.engine.service.character;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 角色三/四文件模型辅助：解析 relations.jsonl，生成 impressions 当前印象快照 */
public final class CharacterDataSupport {

    private CharacterDataSupport() {}

    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> parseRelations(ObjectMapper om, Path file) throws Exception {
        List<Map<String, Object>> out = new ArrayList<>();
        if (file == null || !Files.exists(file)) return out;
        return parseRelations(om, Files.readString(file, StandardCharsets.UTF_8));
    }

    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> parseRelations(ObjectMapper om, String text) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (text == null || text.isBlank()) return out;
        for (String line : text.split("\\R")) {
            String s = line.trim();
            if (s.isEmpty() || s.startsWith("#")) continue;
            try {
                Object v = om.readValue(s, Object.class);
                if (v instanceof Map<?, ?> m) out.add((Map<String, Object>) m);
            } catch (Exception ignored) {
                // 忽略损坏行，加载校验时另行处理
            }
        }
        return out;
    }

    /**
     * 从追加式认知日志生成当前印象视图：
     * - about_other/attitude/reconcile/conflict/learned_secret 更新对某人的印象；
     * - other_knows_me 记录“对方知道我的某条秘密”的主观判断；
     * - 按日志出现顺序折叠，保留 keyEvents。
     */
    public static Map<String, Object> buildImpressions(String observerId, List<Map<String, Object>> relations, int atTurn) {
        Map<String, Map<String, Object>> impressions = new LinkedHashMap<>();
        for (Map<String, Object> e : relations) {
            if (e == null) continue;
            String subject = str(e.get("subject"));
            if (subject.isBlank()) continue;
            String topic = str(e.get("topic"));
            Map<String, Object> cur = impressions.computeIfAbsent(subject, k -> {
                Map<String, Object> im = new LinkedHashMap<>();
                im.put("knownAs", "");
                im.put("knowsIdentity", false);
                im.put("knowsSecretIds", new ArrayList<String>());
                im.put("attitude", "neutral");
                im.put("summary", "");
                im.put("sinceTurn", atTurn);
                im.put("lastEventId", null);
                im.put("lastTopic", "");
                im.put("keyEvents", new ArrayList<Map<String, Object>>());
                return im;
            });
            if (e.get("knownAs") != null && !str(e.get("knownAs")).isBlank()) cur.put("knownAs", str(e.get("knownAs")));
            if (e.get("knowsIdentity") instanceof Boolean b) cur.put("knowsIdentity", b);
            if (e.get("attitude") != null && !str(e.get("attitude")).isBlank()) cur.put("attitude", str(e.get("attitude")));
            // 态度/和解/冲突类记录允许用 from → to 表达当前态度变化
            if ((topic.equals("attitude") || topic.equals("reconcile") || topic.equals("conflict"))
                    && e.get("to") != null && !str(e.get("to")).isBlank()) {
                cur.put("attitude", str(e.get("to")));
            }
            Set<String> known = new LinkedHashSet<>(stringList(cur.get("knowsSecretIds")));
            if (e.get("knowsSecretIds") instanceof List<?> l) for (Object o : l) if (o != null) known.add(String.valueOf(o));
            if (topic.equals("learned_secret") && e.get("secretId") != null) known.add(String.valueOf(e.get("secretId")));
            if (!known.isEmpty()) cur.put("knowsSecretIds", new ArrayList<>(known));
            if (topic.equals("other_knows_me")) {
                Set<String> others = new LinkedHashSet<>(stringList(cur.get("othersKnowMySecretIds")));
                if (e.get("secretId") != null) others.add(String.valueOf(e.get("secretId")));
                if (!others.isEmpty()) cur.put("othersKnowMySecretIds", new ArrayList<>(others));
                if (e.get("confidence") != null) cur.put("otherKnowsConfidence", String.valueOf(e.get("confidence")));
            }
            String text = str(e.get("how"));
            if (text.isBlank()) text = str(e.get("text"));
            // other_knows_me 只记录“对方知道我的秘密”，不改写对这段关系的总体印象摘要
            if (!text.isBlank() && !topic.equals("other_knows_me")) cur.put("summary", text);
            if (topic != null && !topic.isBlank()) cur.put("lastTopic", topic);
            if (e.get("sourceEventId") != null) cur.put("lastEventId", String.valueOf(e.get("sourceEventId")));
            Object ke = e.get("keyEvent");
            boolean isKey = Boolean.TRUE.equals(ke) || "true".equalsIgnoreCase(String.valueOf(ke))
                    || topic.equals("reconcile") || topic.equals("conflict")
                    || (e.get("importance") instanceof Number n && n.doubleValue() >= 0.8);
            if (isKey) {
                List<Map<String, Object>> keys = (List<Map<String, Object>>) cur.get("keyEvents");
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("eventId", e.get("sourceEventId") == null ? e.get("source") : e.get("sourceEventId"));
                item.put("type", topic);
                item.put("how", text);
                keys.add(item);
                if (keys.size() > 8) keys = new ArrayList<>(keys.subList(keys.size() - 8, keys.size()));
                cur.put("keyEvents", keys);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("_generated", true);
        out.put("observer", observerId);
        out.put("generatedAtTurn", atTurn);
        out.put("impressions", impressions);
        return out;
    }

    public static void writeImpressions(ObjectMapper om, Path characterDir, Map<String, Object> impressionsView) throws Exception {
        if (characterDir == null || impressionsView == null) return;
        Path file = characterDir.resolve("impressions.json");
        Path tmp = characterDir.resolve(".impressions.json.tmp");
        Files.writeString(tmp, om.writerWithDefaultPrettyPrinter().writeValueAsString(impressionsView) + "\n",
                StandardCharsets.UTF_8);
        try {
            Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception atomicFailed) {
            Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }

    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> deepCopyList(ObjectMapper om, Object value) {
        if (value == null) return new ArrayList<>();
        return om.convertValue(value,
                om.getTypeFactory().constructCollectionType(List.class, LinkedHashMap.class));
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static List<String> stringList(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List<?> l) for (Object v : l) if (v != null) out.add(String.valueOf(v));
        return out;
    }
}
