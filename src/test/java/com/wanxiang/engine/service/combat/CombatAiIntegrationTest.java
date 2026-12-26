package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.combat.CombatLogKind;
import com.wanxiang.engine.domain.combat.CombatOutcome;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatantSetup;
import com.wanxiang.engine.domain.combat.DamageCommand;
import com.wanxiang.engine.domain.event.Memory;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.state.GameMode;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.state.ActorData;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.store.MemoryStore;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.turn.TurnPipeline;
import com.wanxiang.engine.support.ScriptedLlm;
import com.wanxiang.engine.support.TestLlmConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:wanxiang_combat_ai_test;DB_CLOSE_DELAY=-1;NON_KEYWORDS=DAY,HOUR,MINUTE",
        "spring.jpa.hibernate.ddl-auto=validate",
        "wanxiang.llm.mock=true",
        "wanxiang.combat.ai-action-enabled=true",
        "wanxiang.combat.ai-memory-enabled=true"
})
@Import(TestLlmConfig.class)
class CombatAiIntegrationTest {

    private static Path runtimeTemp;

    @DynamicPropertySource
    static void runtimeDirs(DynamicPropertyRegistry registry) throws Exception {
        runtimeTemp = Files.createTempDirectory("wanxiang-runtime-combat-ai-");
        Path runtimeRoot = runtimeTemp.resolve("runtime");
        Files.createDirectories(runtimeRoot);
        Files.writeString(runtimeRoot.resolve(".active"), "timecop_1924\n");
        registry.add("wanxiang.runtime-dir", runtimeRoot::toString);
    }

    @Autowired CombatLoopService combatLoopService;
    @Autowired CombatCommitService combatCommitService;
    @Autowired TurnPipeline pipeline;
    @Autowired SaveStateStore saveStateStore;
    @Autowired ActorStore actorStore;
    @Autowired MemoryStore memoryStore;
    @Autowired ScriptedLlm scriptedLlm;

    @BeforeEach
    void setUp() {
        for (Actor actor : actorStore.findByKind(ActorKind.INDIVIDUAL)) {
            if (actor.getData() != null && actor.getData().containsKey("combatProfile")) {
                ActorData.of(actor).combatProfile(null);
                actorStore.save(actor);
            }
        }
        scriptedLlm.reset();
        pipeline.reset();
    }

    @Test
    void llmSelectsLegalActionEndsCombatAndLlmWritesGatedMemoryOutsideTransaction() {
        SaveState save = saveStateStore.find(TurnPipeline.SLOT).orElseThrow();
        String heroId = save.getPlayerId();
        String enemyId = actorStore.findByKind(ActorKind.INDIVIDUAL).stream()
                .map(Actor::getId).filter(id -> !id.equals(heroId)).findFirst().orElseThrow();
        CombatState started = combatLoopService.startCombat(List.of(
                new CombatantSetup(enemyId, "enemies"), new CombatantSetup(heroId, "allies")));
        assertEquals(enemyId, started.turnOrder().get(started.activeTurnIndex()));

        scriptedLlm.enqueue(
                "{\"actionId\":\"basic_attack\",\"targetIds\":[\"" + heroId + "\"],\"reason\":\"先发制人\"}",
                "{\"note\":\"我抢先攻击了对手，但最终还是倒下了。\",\"emotion\":\"不甘\",\"salience\":0.8}");

        CombatState afterAction = combatLoopService.autoAction(started.revision());
        assertEquals(1, scriptedLlm.calls());
        assertFalse(scriptedLlm.transactionFlags().get(0), "LLM 行动选择必须在事务外");
        var actionLog = afterAction.log().stream().filter(e -> e.kind() == CombatLogKind.ACTION).findFirst().orElseThrow();
        assertEquals("basic_attack", actionLog.intent().actionId());
        assertEquals(List.of(heroId), actionLog.intent().targetIds());
        assertEquals("先发制人", actionLog.intent().reason());

        CombatState ended = combatCommitService.execute(
                new DamageCommand(heroId, enemyId, 999), afterAction.revision());
        CombatOutcome outcome = combatLoopService.finishCombat(ended.revision());
        assertEquals("allies", outcome.winningSideId());
        assertEquals(2, scriptedLlm.calls());
        assertFalse(scriptedLlm.transactionFlags().get(1), "LLM 战斗记忆生成必须在事务外");
        assertTrue(scriptedLlm.prompts().get(0).contains("合法行动") && scriptedLlm.prompts().get(0).contains("basic_attack"));
        assertTrue(scriptedLlm.prompts().get(1).contains("观察者角色 id：" + enemyId));

        Memory enemyMemory = memoryStore.findByActorIdOrderBySalienceDesc(enemyId).stream()
                .filter(m -> "combat".equals(m.getKind())).findFirst().orElseThrow();
        assertEquals("我抢先攻击了对手，但最终还是倒下了。", enemyMemory.getNote());
        assertEquals("不甘", enemyMemory.getEmotion());
        assertEquals(0.8, enemyMemory.getSalience());
        assertTrue(enemyMemory.getKeywords().contains("combat"));

        SaveStateData finished = SaveStateData.of(saveStateStore.find(TurnPipeline.SLOT).orElseThrow());
        assertEquals(GameMode.STORY, finished.gameSession().mode());
        assertEquals(1, finished.turnNo());
    }

    @Test
    void invalidLlmActionFallsBackToDeterministicLegalAction() {
        SaveState save = saveStateStore.find(TurnPipeline.SLOT).orElseThrow();
        String heroId = save.getPlayerId();
        String enemyId = actorStore.findByKind(ActorKind.INDIVIDUAL).stream()
                .map(Actor::getId).filter(id -> !id.equals(heroId)).findFirst().orElseThrow();
        CombatState started = combatLoopService.startCombat(List.of(
                new CombatantSetup(enemyId, "enemies"), new CombatantSetup(heroId, "allies")));

        scriptedLlm.enqueue("{\"actionId\":\"made_up_skill\",\"targetIds\":[\"" + heroId + "\"]}");
        CombatState afterAction = combatLoopService.autoAction(started.revision());
        assertEquals(1, scriptedLlm.calls());
        assertFalse(scriptedLlm.transactionFlags().get(0));
        var actionLog = afterAction.log().stream().filter(e -> e.kind() == CombatLogKind.ACTION).findFirst().orElseThrow();
        assertEquals("basic_attack", actionLog.intent().actionId(), "非法 LLM 行动应回退确定性选择");
        assertEquals(List.of(heroId), actionLog.intent().targetIds());
        assertTrue(actionLog.intent().reason().isEmpty());
    }

    @Test
    void invalidLlmMemoryFallsBackToDeterministicTemplate() {
        SaveState save = saveStateStore.find(TurnPipeline.SLOT).orElseThrow();
        String heroId = save.getPlayerId();
        String enemyId = actorStore.findByKind(ActorKind.INDIVIDUAL).stream()
                .map(Actor::getId).filter(id -> !id.equals(heroId)).findFirst().orElseThrow();
        CombatState started = combatLoopService.startCombat(List.of(
                new CombatantSetup(enemyId, "enemies"), new CombatantSetup(heroId, "allies")));
        CombatState ended = combatCommitService.execute(
                new DamageCommand(heroId, enemyId, 999), started.revision());

        scriptedLlm.enqueue("not-json");
        combatLoopService.finishCombat(ended.revision());
        assertEquals(1, scriptedLlm.calls());
        assertFalse(scriptedLlm.transactionFlags().get(0));
        Memory enemyMemory = memoryStore.findByActorIdOrderBySalienceDesc(enemyId).stream()
                .filter(m -> "combat".equals(m.getKind())).findFirst().orElseThrow();
        assertTrue(enemyMemory.getNote().contains("战斗失利"), enemyMemory.getNote());
        assertEquals("失利", enemyMemory.getEmotion());
        assertEquals(0.75, enemyMemory.getSalience());
        assertTrue(enemyMemory.getNote().contains("敌人 曾以你为目标")
                || enemyMemory.getNote().contains("你 意图使用")
                || enemyMemory.getNote().contains("对手"));
    }
}
