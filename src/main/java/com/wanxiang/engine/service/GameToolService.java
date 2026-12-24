package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.entity.Event;
import com.wanxiang.engine.entity.Memory;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.repo.EventActorRepo;
import com.wanxiang.engine.repo.EventRepo;
import com.wanxiang.engine.repo.MemoryRepo;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.SaveStateData;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 游戏内只读 GM 工具：供事实层 GM 按需补查历史事件、角色记忆与提议记录。
 * 只读取当前存档相关数据，不修改状态；所有返回结果由调用方限制长度并写入 prompt 审计。
 */
@Service
@RequiredArgsConstructor
public class GameToolService {

    private static final int MAX_RESULT_CHARS = 1500;
    private final EventRepo eventRepo;
    private final EventActorRepo eventActorRepo;
    private final MemoryRepo memoryRepo;
    private final ActorReader actorReader;

    public String execute(SaveState st, String name, JsonNode args) {
        String tool = name == null ? "" : name.trim();
        try {
            return switch (tool) {
                case "search_events" -> searchEvents(st, args);
                case "search_memories" -> searchMemories(st, args);
                case "search_proposals" -> searchProposals(st, args);
                default -> PromptLabels.get("game_tool.006") + tool + PromptLabels.get("game_tool.007");
            };
        } catch (Exception e) {
            return PromptLabels.get("game_tool.008") + (e.getMessage() == null ? "error" : e.getMessage()) + PromptLabels.get("game_tool.007");
        }
    }

    private String searchEvents(SaveState st, JsonNode args) {
        String query = text(args, "query", 120);
        String actorRaw = text(args, "actor", 80);
        int limit = clampLimit(args, 3);
        Set<String> actorEventIds = null;
        if (!actorRaw.isBlank()) {
            ActorView actor = actorReader.find(actorRaw).orElse(null);
            if (actor == null) return PromptLabels.get("game_tool.012");
            actorEventIds = new LinkedHashSet<>();
            for (var ea : eventActorRepo.findByActorId(actor.id())) {
                if (ea != null && ea.getEventId() != null) actorEventIds.add(ea.getEventId());
            }
        }
        if (query.isBlank() && actorEventIds == null) {
            return PromptLabels.get("game_tool.008") + PromptLabels.get("game_tool.022") + PromptLabels.get("game_tool.007");
        }
        List<Event> matches = new ArrayList<>();
        String needle = query.toLowerCase(Locale.ROOT);
        for (Event e : eventRepo.findAllByOrderByDayDescHourDescMinuteDesc()) {
            if (e == null) continue;
            if (actorEventIds != null && !actorEventIds.contains(e.getId())) continue;
            String summary = e.getSummary() == null ? "" : e.getSummary();
            if (!needle.isBlank() && !summary.toLowerCase(Locale.ROOT).contains(needle)) continue;
            matches.add(e);
            if (matches.size() >= limit) break;
        }
        if (matches.isEmpty()) return PromptLabels.get("game_tool.012");
        StringBuilder sb = new StringBuilder();
        for (Event e : matches) {
            sb.append("- [").append(e.getId()).append("] ")
                    .append(PromptLabels.get("game_tool.023")).append(e.getDay()).append(PromptLabels.get("game_tool.024"))
                    .append(String.format("%02d:%02d", e.getHour(), e.getMinute()))
                    .append(PromptLabels.get("game_tool.016")).append(limit(e.getSummary() == null ? "" : e.getSummary(), 260)).append("\n");
        }
        return limit(sb.toString(), MAX_RESULT_CHARS);
    }

    private String searchMemories(SaveState st, JsonNode args) {
        String actorRaw = text(args, "actor", 80);
        if (actorRaw.isBlank()) {
            return PromptLabels.get("game_tool.008") + PromptLabels.get("game_tool.022") + PromptLabels.get("game_tool.007");
        }
        ActorView actor = actorReader.find(actorRaw).orElse(null);
        if (actor == null) return PromptLabels.get("game_tool.013");
        String query = text(args, "query", 120);
        String needle = query.toLowerCase(Locale.ROOT);
        String subjectRaw = text(args, "subject", 80);
        String subjectToken = "";
        if (!subjectRaw.isBlank()) {
            ActorView subject = actorReader.find(subjectRaw).orElse(null);
            if (subject == null) return PromptLabels.get("game_tool.013");
            subjectToken = MemoryMetadataService.subjectToken(subject.id());
        }
        int limit = clampLimit(args, 3);
        List<Memory> matches = new ArrayList<>();
        for (Memory m : memoryRepo.findByActorIdOrderBySalienceDesc(actor.id())) {
            if (m == null || m.getNote() == null || m.getNote().isBlank()) continue;
            if (!subjectToken.isBlank() && (m.getSubjectIds() == null || !m.getSubjectIds().contains(subjectToken))) continue;
            String haystack = m.getNote() + " " + (m.getKeywords() == null ? "" : m.getKeywords());
            if (!needle.isBlank() && !haystack.toLowerCase(Locale.ROOT).contains(needle)) continue;
            matches.add(m);
            if (matches.size() >= limit) break;
        }
        if (matches.isEmpty()) return PromptLabels.get("game_tool.013");
        matches.sort(Comparator.comparingInt(Memory::getDay).thenComparingInt(Memory::getHour).thenComparingInt(Memory::getMinute));
        StringBuilder sb = new StringBuilder();
        for (Memory m : matches) {
            sb.append("- ").append(actor.name())
                    .append(PromptLabels.get("game_tool.023")).append(m.getDay()).append(PromptLabels.get("game_tool.024"))
                    .append(String.format("%02d:%02d", m.getHour(), m.getMinute()));
            if (m.getEmotion() != null && !m.getEmotion().isBlank()) sb.append(PromptLabels.get("game_tool.017")).append(m.getEmotion());
            sb.append(PromptLabels.get("game_tool.016")).append(limit(m.getNote(), 220)).append("\n");
        }
        return limit(sb.toString(), MAX_RESULT_CHARS);
    }

    private String searchProposals(SaveState st, JsonNode args) {
        String actorRaw = text(args, "actor", 80);
        String status = text(args, "status", 32).toLowerCase(Locale.ROOT);
        int limit = clampLimit(args, 3);
        String actorId = "";
        if (!actorRaw.isBlank()) {
            ActorView actor = actorReader.find(actorRaw).orElse(null);
            if (actor == null) return PromptLabels.get("game_tool.014");
            actorId = actor.id();
        }
        Map<String, Object> all = st == null ? Map.of() : SaveStateData.of(st).pendingProposals();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Object o : all.values()) {
            if (!(o instanceof Map<?, ?> m)) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : m.entrySet()) if (e.getKey() != null) row.put(String.valueOf(e.getKey()), e.getValue());
            String fromId = str(row.get("fromId"));
            String toId = str(row.get("toId"));
            if (!actorId.isBlank() && !actorId.equals(fromId) && !actorId.equals(toId)) continue;
            String stv = str(row.get("status")).toLowerCase(Locale.ROOT);
            if (!status.isBlank() && !"all".equals(status) && !status.equals(stv)) continue;
            rows.add(row);
        }
        rows.sort((a, b) -> Integer.compare(StateData.num(b.get("updatedTurn"), StateData.num(b.get("createdTurn"), 0)),
                StateData.num(a.get("updatedTurn"), StateData.num(a.get("createdTurn"), 0))));
        if (rows.isEmpty()) return PromptLabels.get("game_tool.014");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < rows.size() && i < limit; i++) {
            Map<String, Object> p = rows.get(i);
            sb.append("- [").append(str(p.get("id"))).append("] ").append(str(p.get("from"))).append(" -> ")
                    .append(str(p.get("to"))).append(PromptLabels.get("game_tool.018")).append(str(p.get("status")))
                    .append(PromptLabels.get("game_tool.016")).append(limit(str(p.get("topic")), 80));
            if (!str(p.get("suggestedGoal")).isBlank()) sb.append(PromptLabels.get("game_tool.019")).append(limit(str(p.get("suggestedGoal")), 120));
            if (!str(p.get("condition")).isBlank()) sb.append(PromptLabels.get("game_tool.025")).append(PromptLabels.get("game_tool.004")).append(limit(str(p.get("condition")), 120));
            if (!str(p.get("reason")).isBlank()) sb.append(PromptLabels.get("game_tool.020")).append(limit(str(p.get("reason")), 120));
            sb.append("\n");
        }
        return limit(sb.toString(), MAX_RESULT_CHARS);
    }

    private static String text(JsonNode args, String key, int max) {
        if (args == null || !args.isObject()) return "";
        String v = args.path(key).asText("").trim();
        return v.length() > max ? v.substring(0, max) : v;
    }

    private static int clampLimit(JsonNode args, int def) {
        int n = args != null && args.path("limit").isNumber() ? args.path("limit").asInt(def) : def;
        return Math.max(1, Math.min(5, n));
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static String limit(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
