package com.wanxiang.engine.service;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.domain.event.Memory;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.store.MemoryStore;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.character.CharacterInputBuilder;
import com.wanxiang.engine.service.character.CharacterMemorySlice;
import com.wanxiang.engine.service.character.CharacterViewBuilder;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.turn.TurnPipeline;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:wanxiang_memory_prefetch_test;DB_CLOSE_DELAY=-1;NON_KEYWORDS=DAY,HOUR,MINUTE",
        "spring.jpa.hibernate.ddl-auto=validate",
        "wanxiang.llm.mock=true"
})
class MemoryPrefetchServiceTest {

    private static Path runtimeTemp;

    @DynamicPropertySource
    static void runtimeDirs(DynamicPropertyRegistry registry) throws Exception {
        runtimeTemp = Files.createTempDirectory("wanxiang-runtime-prefetch-");
        Path runtimeRoot = runtimeTemp.resolve("runtime");
        Files.createDirectories(runtimeRoot);
        Files.writeString(runtimeRoot.resolve(".active"), "timecop_1924\n");
        registry.add("wanxiang.runtime-dir", runtimeRoot::toString);
    }

    @Autowired MemoryPrefetchService prefetchService;
    @Autowired CharacterViewBuilder viewBuilder;
    @Autowired CharacterInputBuilder characterInputBuilder;
    @Autowired MemoryStore memoryRepo;
    @Autowired SaveStateStore saveRepo;
    @Autowired ActorStore actorRepo;
    @Autowired KnowledgeService knowledgeService;

    @Test
    void prefetchesRelevantLimitedSliceAndFallsBackOnDemand() {
        SaveState st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        Actor actor = actorRepo.findAll().stream()
                .filter(a -> a.getKind() == ActorKind.INDIVIDUAL)
                .filter(a -> a.getControl() == Control.AI)
                .sorted(Comparator.comparing(Actor::getId))
                .findFirst().orElseThrow();
        List<String> ids = new ArrayList<>();
        List<Memory> saved = new ArrayList<>();
        try {
            saved.add(saveMemory(ids, actor, "无关旧事：站台钟声", 0.95, 1, 8, 0));
            saved.add(saveMemory(ids, actor, "关于 PREFETCH_MARKER 的第一条关键记忆", 0.2, 1, 9, 0));
            saved.add(saveMemory(ids, actor, "关于 PREFETCH_MARKER 的第二条记忆", 0.3, 1, 9, 10));
            saved.add(saveMemory(ids, actor, "关于 PREFETCH_MARKER 的第三条记忆", 0.4, 1, 9, 20));

            String input = actor.getName() + "，请回忆 PREFETCH_MARKER 的事";
            MemoryPrefetchService.PrefetchPlan plan = prefetchService.prefetch(st, input);

            assertTrue(plan.slices().containsKey(actor.getId()), "玩家点名的角色应进入预取候选");
            CharacterMemorySlice slice = plan.slices().get(actor.getId());
            assertTrue(slice.memories().size() <= 3, "每个角色最多预取 3 条记忆");
            assertTrue(slice.memories().stream().anyMatch(m -> m.contains("PREFETCH_MARKER")),
                    "预取切片应优先包含与当前输入相关的记忆");
            assertTrue(slice.memories().stream().noneMatch(m -> m.contains("无关旧事")),
                    "低相关旧记忆不应挤占相关记忆名额");
            assertTrue(slice.recentEvents().size() <= 3, "近期事件切片同样设上限");

            CharacterMemorySlice hit = prefetchService.resolve(plan, st, actor, input);
            assertEquals(slice.memories(), hit.memories());

            CharacterMemorySlice fallback = prefetchService.resolve(
                    new MemoryPrefetchService.PrefetchPlan("PREFETCH_MARKER", Map.of()), st, actor, "PREFETCH_MARKER");
            assertTrue(fallback.memories().stream().anyMatch(m -> m.contains("PREFETCH_MARKER")),
                    "预取未命中时应按需从数据库读取");

            Map<String, Object> view = viewBuilder.buildView(st, actor, null, true, slice);
            assertTrue(((List<?>) view.get("memories")).size() <= 3);
        } finally {
            for (String id : ids) memoryRepo.deleteById(id);
        }
    }

    @Test
    void prefetchesSubjectMemoriesForMentionedTarget() {
        SaveState st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        List<Actor> ai = actorRepo.findAll().stream()
                .filter(a -> a.getKind() == ActorKind.INDIVIDUAL)
                .filter(a -> a.getControl() == Control.AI)
                .sorted(Comparator.comparing(Actor::getId))
                .toList();
        assertTrue(ai.size() >= 2, "测试剧本需要至少两个 AI 角色");
        Actor speaker = ai.get(0);
        Actor target = ai.get(1);
        List<String> ids = new ArrayList<>();
        try {
            saveMemoryWithSubjects(ids, speaker, "关于 " + target.getName() + " 的专项记忆标记一", 0.7,
                    "," + target.getId() + ",", 1, 10, 0);
            saveMemoryWithSubjects(ids, speaker, "关于 " + target.getName() + " 的专项记忆标记二", 0.5,
                    "," + target.getId() + ",", 1, 10, 5);
            saveMemoryWithSubjects(ids, speaker, "无关角色的普通记忆", 0.9, ",c_someone_else,", 1, 10, 10);

            String targetDisplay = knowledgeService.displayNameFor(speaker.getId(), target);
            String input = speaker.getName() + "，你怎么看 " + targetDisplay + "？";
            MemoryPrefetchService.PrefetchPlan plan = prefetchService.prefetch(st, input);
            assertTrue(plan.slices().containsKey(speaker.getId()));
            CharacterMemorySlice slice = plan.slices().get(speaker.getId());
            assertTrue(slice.subjectMemories().stream().anyMatch(m -> m.contains("专项记忆标记一")),
                    "提到目标角色时应专项取回与其相关的结构化记忆");
            assertTrue(slice.subjectMemories().stream().anyMatch(m -> m.contains("专项记忆标记二")));
            assertFalse(slice.subjectMemories().stream().anyMatch(m -> m.contains("无关角色的普通记忆")));
            assertEquals(targetDisplay, slice.subjectName(), "专项记忆标题应使用观察者视角的公开称呼");
            if (!targetDisplay.equals(target.getName())) {
                assertNotEquals(target.getName(), slice.subjectName(), "标题不得泄露未识破角色真名");
            }

            Map<String, Object> view = viewBuilder.buildView(st, speaker, null, true, slice);
            String prompt = characterInputBuilder.buildInput(st, speaker, view, input, null);
            assertTrue(prompt.contains("相关记忆"), "角色 prompt 应包含专项记忆区块");
            assertTrue(prompt.contains("专项记忆标记一"));
        } finally {
            for (String id : ids) memoryRepo.deleteById(id);
        }
    }

    private Memory saveMemory(List<String> ids, Actor actor, String note, double salience, int day, int hour, int minute) {
        return saveMemoryWithSubjects(ids, actor, note, salience, "", day, hour, minute);
    }

    private Memory saveMemoryWithSubjects(List<String> ids, Actor actor, String note, double salience,
                                          String subjectIds, int day, int hour, int minute) {
        String id = "m_pf_" + (ids.size() + 1) + "_" + Long.toString(System.nanoTime(), 36);
        if (id.length() > 16) id = id.substring(0, 16);
        ids.add(id);
        Memory m = Memory.builder().id(id).actorId(actor.getId()).eventId("e_pf_" + ids.size())
                .note(note).emotion("专注").salience(salience).day(day).hour(hour).minute(minute).important(false)
                .subjectIds(subjectIds).build();
        return memoryRepo.save(m);
    }
}
