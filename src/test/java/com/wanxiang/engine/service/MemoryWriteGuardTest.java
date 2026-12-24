package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.domain.event.Memory;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.store.EventStore;
import com.wanxiang.engine.service.store.MemoryStore;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.turn.TurnPipeline;
import com.wanxiang.engine.service.turn.TurnStateApplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:wanxiang_memory_write_test;DB_CLOSE_DELAY=-1;NON_KEYWORDS=DAY,HOUR,MINUTE",
        "spring.jpa.hibernate.ddl-auto=validate",
        "wanxiang.llm.mock=true"
})
class MemoryWriteGuardTest {

    private static Path runtimeTemp;

    @DynamicPropertySource
    static void runtimeDirs(DynamicPropertyRegistry registry) throws Exception {
        runtimeTemp = Files.createTempDirectory("wanxiang-runtime-memory-write-");
        Path runtimeRoot = runtimeTemp.resolve("runtime");
        Files.createDirectories(runtimeRoot);
        Files.writeString(runtimeRoot.resolve(".active"), "timecop_1924\n");
        registry.add("wanxiang.runtime-dir", runtimeRoot::toString);
    }

    @Autowired TurnStateApplier turnStateApplier;
    @Autowired SaveStateStore saveRepo;
    @Autowired ActorStore actorRepo;
    @Autowired ObjectMapper om;
    @Autowired MemoryStore memoryRepo;
    @Autowired EventStore eventRepo;

    @Test
    void deduplicatesMemoryNotesCapsNewMemoriesPerActorAndKeepsStandaloneNotes() throws Exception {
        SaveState st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        List<Actor> ai = actorRepo.findAll().stream()
                .filter(a -> a.getKind() == ActorKind.INDIVIDUAL)
                .filter(a -> a.getControl() == Control.AI)
                .sorted(Comparator.comparing(Actor::getId))
                .toList();
        assertTrue(ai.size() >= 2);
        Actor actor = ai.get(0);
        Actor subjectActor = ai.get(1);
        List<String> eventIds = new ArrayList<>();
        try {
            // 4 个事件使用同一个主观 note：只落 1 条，不重复堆积
            Map<String, Object> note = new LinkedHashMap<>();
            note.put("note", "同一记忆标记");
            note.put("emotion", "平静");
            note.put("salience", 0.6);
            Map<String, Object> deltas = new LinkedHashMap<>();
            deltas.put("memory_notes", Map.of(actor.getName(), note));
            List<Map<String, Object>> events = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                events.add(Map.of("summary", "重复事件 " + i + " 涉及 " + subjectActor.getName(), "witnessed_by", List.of(actor.getId())));
            }
            deltas.put("newEvents", events);
            JsonNode first = om.valueToTree(deltas);
            turnStateApplier.recordEventsAndMemories(st, first, eventIds);
            Memory firstMemory = memoriesFor(actor.getId()).stream()
                    .filter(m -> "同一记忆标记".equals(m.getNote())).findFirst().orElseThrow();
            assertEquals(1, memoriesFor(actor.getId()).stream().filter(m -> "同一记忆标记".equals(m.getNote())).count());
            assertTrue(firstMemory.getSubjectIds().contains("," + subjectActor.getId() + ","),
                    "事件摘要提到的角色应写入 subjectIds");
            assertEquals("event", firstMemory.getKind());
            assertTrue(firstMemory.getTurnNo() > 0);

            // 4 个不同事件：每角色每回合最多新增 3 条
            eventIds.clear();
            Map<String, Object> distinct = new LinkedHashMap<>();
            distinct.put("newEvents", List.of(
                    Map.of("summary", "独立事件 A", "witnessed_by", List.of(actor.getId())),
                    Map.of("summary", "独立事件 B", "witnessed_by", List.of(actor.getId())),
                    Map.of("summary", "独立事件 C", "witnessed_by", List.of(actor.getId())),
                    Map.of("summary", "独立事件 D", "witnessed_by", List.of(actor.getId()))));
            int before = memoriesFor(actor.getId()).size();
            turnStateApplier.recordEventsAndMemories(st, om.valueToTree(distinct), eventIds);
            assertEquals(before + 3, memoriesFor(actor.getId()).size(), "超过上限的次要注意不应继续新增记忆");

            // 没有 newEvents 时，memory_notes 仍应独立落库
            Map<String, Object> standaloneNote = new LinkedHashMap<>();
            standaloneNote.put("note", "独立记忆标记");
            standaloneNote.put("emotion", "专注");
            standaloneNote.put("salience", 0.7);
            standaloneNote.put("subjects", List.of(subjectActor.getId()));
            standaloneNote.put("keywords", List.of("独立", "记忆"));
            Map<String, Object> standalone = new LinkedHashMap<>();
            standalone.put("memory_notes", Map.of(actor.getName(), standaloneNote));
            turnStateApplier.recordEventsAndMemories(st, om.valueToTree(standalone), eventIds);
            Memory saved = memoriesFor(actor.getId()).stream()
                    .filter(m -> "独立记忆标记".equals(m.getNote())).findFirst().orElseThrow();
            assertEquals("", saved.getEventId());
            assertEquals("专注", saved.getEmotion());
            assertTrue(saved.getSubjectIds().contains("," + subjectActor.getId() + ","), "显式 subjects 应解析为角色 id");
            assertTrue(saved.getKeywords().contains("独立") && saved.getKeywords().contains("记忆"));
            assertEquals("note", saved.getKind());
        } finally {
            for (String eventId : eventIds) {
                eventRepo.findEventActorsByEventId(eventId).forEach(eventRepo::deleteEventActor);
                if (eventRepo.existsById(eventId)) eventRepo.deleteById(eventId);
            }
            for (Memory m : memoriesFor(actor.getId())) {
                if (m.getNote() != null && (m.getNote().contains("同一记忆标记") || m.getNote().contains("独立事件")
                        || m.getNote().contains("独立记忆标记"))) memoryRepo.deleteById(m.getId());
            }
            // 清理本测试创建的孤立事件（重复事件场景里 eventIds 被清空后未删）
            eventRepo.findAll().stream()
                    .filter(e -> e.getSummary() != null && e.getSummary().startsWith("重复事件 "))
                    .forEach(e -> {
                        eventRepo.findEventActorsByEventId(e.getId()).forEach(eventRepo::deleteEventActor);
                        eventRepo.deleteById(e.getId());
                    });
        }
    }

    private List<Memory> memoriesFor(String actorId) {
        return memoryRepo.findByActorIdOrderBySalienceDesc(actorId);
    }
}
