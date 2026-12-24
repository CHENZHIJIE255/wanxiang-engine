package com.wanxiang.engine.service.character;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.event.Event;
import com.wanxiang.engine.domain.event.Memory;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.store.MemoryStore;
import com.wanxiang.engine.service.ActorDisplayNameResolver;
import com.wanxiang.engine.service.ActorImpressionResolver;
import com.wanxiang.engine.service.MemoryMetadataService;
import com.wanxiang.engine.service.TurnReadContext;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.knowledge.ObserverTextSanitizer;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 角色记忆视图构建器：从 CharacterViewBuilder 抽离记忆/近期事件/专项记忆筛选与脱敏标题逻辑。
 * 仅做只读数据库查询和记忆排序，不拼装完整 prompt。
 */
@Service
@RequiredArgsConstructor
public class CharacterMemoryViewBuilder {

    private static final int MEMORY_SLICE_LIMIT = 3;
    private static final int RECENT_EVENT_LIMIT = 3;
    private static final int SUBJECT_MEMORY_LIMIT = 6;
    private static final int QUERY_FACT_CHARS = 600;

    private final MemoryStore memoryStore;
    private final ActorReader actorReader;
    private final KnowledgeService knowledgeService;
    private final ObserverTextSanitizer observerTextSanitizer;
    private final ActorImpressionResolver impressionResolver;
    private final ActorDisplayNameResolver displayNameResolver;

    public CharacterMemorySlice buildMemorySlice(SaveState st, Actor observer, String query) {
        return buildMemorySlice(st, observer, query, null);
    }

    /** 生成通用记忆切片，并在提供 subjectActorId 时额外取回该观察者关于目标角色的结构化记忆（最多 6 条）。 */
    public CharacterMemorySlice buildMemorySlice(SaveState st, Actor observer, String query, String subjectActorId) {
        if (st == null || observer == null) return CharacterMemorySlice.EMPTY;
        return buildMemorySliceCore(st, observer.getId(),
                (state, text) -> observerTextSanitizer.sanitizeForObserver(state, observer, text),
                query, subjectActorId);
    }

    public CharacterMemorySlice buildMemorySliceView(SaveState st, ActorView observer, String query, String subjectActorId) {
        if (st == null || observer == null) return CharacterMemorySlice.EMPTY;
        return buildMemorySliceCore(st, observer.id(),
                (state, text) -> observerTextSanitizer.sanitizeForObserverView(state, observer, text),
                query, subjectActorId);
    }

    private interface ObserverSanitizer {
        String sanitize(SaveState st, String text);
    }

    private CharacterMemorySlice buildMemorySliceCore(SaveState st, String observerId, ObserverSanitizer sanitizer,
                                                      String query, String subjectActorId) {
        TurnReadContext readContext = new TurnReadContext(actorReader, impressionResolver, displayNameResolver);
        List<String> recentEvents = new ArrayList<>();
        for (Event e : knowledgeService.visibleEvents(observerId, 12)) {
            String rel = sanitizer.sanitize(st, knowledgeService.relevantSummaryFor(observerId, e.getSummary()));
            if (!rel.isBlank() && !recentEvents.contains(rel)) recentEvents.add(rel);
        }
        if (recentEvents.size() > RECENT_EVENT_LIMIT) {
            recentEvents = new ArrayList<>(recentEvents.subList(recentEvents.size() - RECENT_EVENT_LIMIT, recentEvents.size()));
        }

        List<String> subjectMemories = new ArrayList<>();
        if (subjectActorId != null && !subjectActorId.isBlank() && !subjectActorId.equals(observerId)) {
            String token = MemoryMetadataService.subjectToken(subjectActorId);
            for (Memory m : memoryStore.findByActorIdAndSubjectIdsContainingOrderBySalienceDesc(observerId, token)) {
                String note = sanitizeMemoryNote(st, observerId, sanitizer, m);
                if (note == null || subjectMemories.contains(note)) continue;
                subjectMemories.add(note);
                if (subjectMemories.size() >= SUBJECT_MEMORY_LIMIT) break;
            }
        }

        Set<String> terms = queryTerms(query);
        List<MemoryCandidate> candidates = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int order = 0;
        for (Memory m : memoryStore.findByActorIdOrderBySalienceDesc(observerId)) {
            String note = sanitizeMemoryNote(st, observerId, sanitizer, m);
            if (note == null || subjectMemories.contains(note) || !seen.add(note)) continue;
            double score = m.getSalience() * 1.5 + (m.isImportant() ? 0.6 : 0.0);
            String lower = note.toLowerCase(Locale.ROOT);
            int hits = 0;
            for (String term : terms) if (lower.contains(term)) hits++;
            if (hits > 0) score += Math.min(4, hits) * 0.6;
            // 很轻的近期加权，避免完全忽略新近但 salience 略低的记忆
            score += Math.min(0.2, (m.getDay() * 1440 + m.getHour() * 60 + m.getMinute()) / 100000.0);
            candidates.add(new MemoryCandidate(note, score, order++));
        }
        candidates.sort((a, b) -> {
            int cmp = Double.compare(b.score(), a.score());
            return cmp != 0 ? cmp : Integer.compare(a.order(), b.order());
        });
        List<String> memories = new ArrayList<>();
        for (MemoryCandidate c : candidates) {
            if (memories.size() >= MEMORY_SLICE_LIMIT) break;
            memories.add(c.note());
        }
        String subjectLabel = "";
        if (!subjectMemories.isEmpty() && subjectActorId != null && !subjectActorId.isBlank()) {
            ActorView subject = readContext.actor(subjectActorId);
            if (subject != null) {
                // 标题必须使用观察者视角的称呼并再次脱敏，避免未识破角色真名泄露
                subjectLabel = sanitizer.sanitize(st, readContext.displayNameFor(observerId, subject));
            }
        }
        return new CharacterMemorySlice(List.copyOf(memories), List.copyOf(recentEvents),
                List.copyOf(subjectMemories), subjectLabel);
    }

    /** 当前输入 + 上一回合事实摘要作为记忆相关性查询文本（限制长度，避免把整份上下文带进来）。 */
    public String buildQuery(SaveState st, String playerInput) {
        StringBuilder sb = new StringBuilder(playerInput == null ? "" : playerInput);
        if (st != null) {
            List<Map<String, Object>> facts = SaveStateData.of(st).lastFacts();
            if (!facts.isEmpty()) {
                List<Map<String, Object>> tail = facts.size() > 4 ? facts.subList(facts.size() - 4, facts.size()) : facts;
                for (Map<String, Object> f : tail) {
                    for (String key : List.of("name", "did", "result", "player_sees")) {
                        Object v = f.get(key);
                        if (v != null && !String.valueOf(v).isBlank()) sb.append(' ').append(v);
                    }
                }
            }
        }
        return sb.length() > QUERY_FACT_CHARS ? sb.substring(0, QUERY_FACT_CHARS) : sb.toString();
    }

    private String sanitizeMemoryNote(SaveState st, String observerId, ObserverSanitizer sanitizer, Memory m) {
        if (m == null) return null;
        String note = m.getNote();
        if (note == null || note.isBlank()) return null;
        if (note.startsWith(PromptLabels.get("character_view_builder.002"))) {
            String rel = sanitizer.sanitize(st, knowledgeService.relevantSummaryFor(observerId, note.substring(3)));
            if (rel.isBlank()) return null;
            return PromptLabels.get("character_view_builder.002") + rel;
        }
        note = sanitizer.sanitize(st, note);
        return note.isBlank() ? null : note;
    }

    private record MemoryCandidate(String note, double score, int order) {}

    private static Set<String> queryTerms(String text) {
        Set<String> terms = new LinkedHashSet<>();
        if (text == null || text.isBlank()) return terms;
        String lower = text.toLowerCase(Locale.ROOT);
        for (String part : lower.split("[^\\p{L}\\p{N}]+")) {
            if (part.length() < 2) continue;
            boolean hasHan = part.codePoints().anyMatch(cp -> Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN);
            if (hasHan) {
                if (part.length() <= 4) terms.add(part);
                for (int i = 0; i + 1 < part.length(); i++) {
                    String bigram = part.substring(i, i + 2);
                    if (!bigram.isBlank()) terms.add(bigram);
                }
            } else {
                terms.add(part);
            }
        }
        return terms;
    }
}
