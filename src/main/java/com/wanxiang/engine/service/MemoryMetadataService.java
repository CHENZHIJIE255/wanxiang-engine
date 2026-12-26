package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 记忆结构化元数据：相关角色（subjectIds）、类型、关键词。
 * 不调用 LLM；根据 event 摘要/主观 note 中出现的角色名与别名自动标注相关角色，并支持 memory_notes 显式提供 subject/subjects。
 */
@Service
@RequiredArgsConstructor
public class MemoryMetadataService {

    private static final int MAX_SUBJECTS = 8;
    private static final int MAX_KEYWORDS = 24;
    private static final Set<String> STOP_WORDS = Set.of(
            "的了", "是在", "是对", "我们", "你们", "他们", "这个", "那个", "以及", "因为", "所以",
            "但是", "如果", "然后", "什么", "怎么", "没有", "可以", "已经", "一个", "不是", "就是",
            "还是", "只是", "关于", "进行", "自己", "对方");

    private final ActorReader actorReader;
    private final ActorMentionResolver mentionMatcher;

    public String subjectIds(String ownerActorId, String text, JsonNode noteNode) {
        Set<String> ids = new LinkedHashSet<>();
        if (noteNode != null && noteNode.isObject()) {
            addExplicitSubjects(ids, ownerActorId, noteNode.get("subject"));
            addExplicitSubjects(ids, ownerActorId, noteNode.get("subjects"));
            addExplicitSubjects(ids, ownerActorId, noteNode.get("subjectIds"));
        }
        String haystack = text == null ? "" : text;
        if (!haystack.isBlank()) {
            for (ActorView a : actorReader.allIndividuals()) {
                if (a == null || a.id() == null || a.id().equals(ownerActorId)) continue;
                if (a.kind() != ActorKind.INDIVIDUAL) continue;
                if (mentionMatcher.mentions(haystack, a)) {
                    ids.add(a.id());
                    if (ids.size() >= MAX_SUBJECTS) break;
                }
            }
        }
        return serialize(ids);
    }

    public String kind(JsonNode noteNode, String defaultKind) {
        String kind = noteNode != null && noteNode.isObject() ? noteNode.path("kind").asText("").trim() : "";
        if (kind.isBlank()) kind = defaultKind == null ? "event" : defaultKind;
        if (kind.length() > 16) kind = kind.substring(0, 16);
        return kind;
    }

    public String keywords(String note, JsonNode noteNode) {
        Set<String> out = new LinkedHashSet<>();
        if (noteNode != null && noteNode.isObject()) {
            JsonNode raw = noteNode.get("keywords");
            if (raw != null) {
                if (raw.isArray()) {
                    for (JsonNode n : raw) addKeyword(out, n.asText(""));
                } else {
                    for (String part : raw.asText("").split("[,，、\\s]+")) addKeyword(out, part);
                }
            }
        }
        if (out.isEmpty() && note != null && !note.isBlank()) {
            String lower = note.toLowerCase(Locale.ROOT);
            for (String part : lower.split("[^\\p{L}\\p{N}]+")) {
                if (part.length() < 2) continue;
                boolean hasHan = part.codePoints().anyMatch(cp -> Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN);
                if (hasHan) {
                    for (int i = 0; i + 1 < part.length() && out.size() < MAX_KEYWORDS; i++) {
                        String bg = part.substring(i, i + 2);
                        if (!bg.isBlank() && !STOP_WORDS.contains(bg)) out.add(bg);
                    }
                } else {
                    addKeyword(out, part);
                }
                if (out.size() >= MAX_KEYWORDS) break;
            }
        }
        String joined = String.join(",", out);
        return joined.length() > 512 ? joined.substring(0, 512) : joined;
    }

    /** 把逗号包围的 subjectIds 字段解析为 id 列表（兼容普通逗号分隔）。 */
    public static List<String> parseSubjectIds(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null || raw.isBlank()) return out;
        for (String part : raw.split(",")) {
            String id = part.trim();
            if (!id.isEmpty()) out.add(id);
        }
        return out;
    }

    public static String subjectToken(String actorId) {
        return actorId == null || actorId.isBlank() ? "" : "," + actorId.trim() + ",";
    }

    /** 把相关角色 id 集合编码为 subjectIds 字段格式（`,` 包围逗号分隔，与 subjectToken 匹配）。 */
    public static String serializeSubjectIds(java.util.Collection<String> subjectIds) {
        if (subjectIds == null || subjectIds.isEmpty()) return "";
        java.util.LinkedHashSet<String> ids = new java.util.LinkedHashSet<>();
        for (String id : subjectIds) {
            if (id != null && !id.isBlank()) ids.add(id.trim());
        }
        return serialize(ids);
    }

    private void addExplicitSubjects(Set<String> ids, String ownerActorId, JsonNode raw) {
        if (raw == null || raw.isNull()) return;
        if (raw.isArray()) {
            for (JsonNode n : raw) addExplicitSubject(ids, ownerActorId, n.asText(""));
        } else {
            for (String part : raw.asText("").split("[,，、]+")) addExplicitSubject(ids, ownerActorId, part);
        }
    }

    private void addExplicitSubject(Set<String> ids, String ownerActorId, String raw) {
        if (raw == null || raw.isBlank() || ids.size() >= MAX_SUBJECTS) return;
        ActorView a = actorReader.find(raw.trim()).orElse(null);
        if (a != null && a.id() != null && !a.id().equals(ownerActorId)) ids.add(a.id());
    }

    private static void addKeyword(Set<String> out, String raw) {
        if (raw == null || out.size() >= MAX_KEYWORDS) return;
        String w = raw.trim().toLowerCase(Locale.ROOT);
        if (w.length() >= 2 && !STOP_WORDS.contains(w)) out.add(w);
    }

    private static String serialize(Set<String> ids) {
        if (ids.isEmpty()) return "";
        return "," + String.join(",", ids) + ",";
    }
}
