package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.combat.AdvanceTurnCommand;
import com.wanxiang.engine.domain.combat.CombatActionRequest;
import com.wanxiang.engine.domain.combat.CombatJoinProposal;
import com.wanxiang.engine.domain.combat.CombatantSetup;
import com.wanxiang.engine.domain.combat.CombatLogKind;
import com.wanxiang.engine.domain.combat.CombatOutcome;
import com.wanxiang.engine.domain.combat.CombatStartProposal;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.DamageCommand;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.state.GameMode;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.state.ActorData;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.store.EventStore;
import com.wanxiang.engine.service.store.MemoryStore;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.turn.TurnPipeline;
import com.wanxiang.engine.service.turn.TurnSnapshotService;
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
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:wanxiang_combat_test;DB_CLOSE_DELAY=-1;NON_KEYWORDS=DAY,HOUR,MINUTE",
        "spring.jpa.hibernate.ddl-auto=validate",
        "wanxiang.llm.mock=true"
})
@Import(TestLlmConfig.class)
class CombatLoopIntegrationTest {

    private static Path runtimeTemp;

    @DynamicPropertySource
    static void runtimeDirs(DynamicPropertyRegistry registry) throws Exception {
        runtimeTemp = Files.createTempDirectory("wanxiang-runtime-combat-");
        Path runtimeRoot = runtimeTemp.resolve("runtime");
        Files.createDirectories(runtimeRoot);
        Files.writeString(runtimeRoot.resolve(".active"), "timecop_1924\n");
        registry.add("wanxiang.runtime-dir", runtimeRoot::toString);
    }

    @Autowired CombatLoopService combatLoopService;
    @Autowired CombatCommitService combatCommitService;
    @Autowired TurnPipeline pipeline;
    @Autowired TurnSnapshotService snapshotService;
    @Autowired SaveStateStore saveStateStore;
    @Autowired ActorStore actorStore;
    @Autowired EventStore eventStore;
    @Autowired MemoryStore memoryStore;

    @BeforeEach
    void setUp() {
        for (Actor actor : actorStore.findByKind(ActorKind.INDIVIDUAL)) {
            if (hasCombatProfile(actor)) {
                ActorData.of(actor).combatProfile(null);
                actorStore.save(actor);
            }
        }
        pipeline.reset();
    }

    private static boolean hasCombatProfile(Actor actor) {
        return actor.getData() != null && actor.getData().containsKey("combatProfile");
    }

    @Test
    void completesMultiSideCombatWithMidJoinAndRollsBackWholeEncounter() throws Exception {
        SaveState initial = saveStateStore.find(TurnPipeline.SLOT).orElseThrow();
        SaveStateData initialData = SaveStateData.of(initial);
        assertEquals(0, initialData.turnNo());
        assertEquals(GameMode.STORY, initialData.gameSession().mode());

        String heroId = initial.getPlayerId();
        List<String> others = actorStore.findByKind(ActorKind.INDIVIDUAL).stream()
                .map(Actor::getId)
                .filter(id -> !id.equals(heroId))
                .distinct()
                .toList();
        assertTrue(others.size() >= 4, "scenario fixture must provide enough individual actors");
        String allyId = others.get(1);
        String enemyId = others.get(0);
        String enemy2Id = others.get(2);
        String joinerId = others.get(3);

        CombatState started = combatLoopService.startCombat(new CombatStartProposal(
                heroId, List.of(enemyId), List.of(allyId), List.of(enemy2Id), "伏击"));
        assertEquals("initiator", started.combatant(heroId).orElseThrow().side());
        assertEquals("initiator", started.combatant(allyId).orElseThrow().side());
        assertEquals("target", started.combatant(enemyId).orElseThrow().side());
        assertEquals("target", started.combatant(enemy2Id).orElseThrow().side());
        assertEquals(0, started.revision());
        CombatState active = combatLoopService.currentCombatState().orElseThrow();
        assertEquals(started.encounterId(), active.encounterId());
        assertEquals(GameMode.COMBAT, SaveStateData.of(saveStateStore.find(TurnPipeline.SLOT).orElseThrow())
                .gameSession().mode());
        assertEquals(0, SaveStateData.of(saveStateStore.find(TurnPipeline.SLOT).orElseThrow()).turnNo(),
                "进入战斗不推进外层 turnNo");

        CombatState afterAction = combatLoopService.submitAction(
                new CombatActionRequest(heroId, CombatActionCatalog.BASIC_ATTACK, List.of(enemyId)), 0);
        assertEquals(1, afterAction.revision());
        assertTrue(afterAction.log().stream().anyMatch(e -> e.kind() == CombatLogKind.ACTION));
        assertTrue(afterAction.log().stream().anyMatch(e -> e.kind() == CombatLogKind.CHECK));
        assertEquals(1, afterAction.activeTurnIndex(), "行动后轮到下一位");

        CombatState afterJoin = combatLoopService.joinCombat(new CombatJoinProposal(joinerId, "third"), 1);
        assertEquals(2, afterJoin.revision());
        assertEquals(List.of(heroId, enemyId, allyId, enemy2Id, joinerId), afterJoin.turnOrder());
        assertEquals("third", afterJoin.combatant(joinerId).orElseThrow().side());
        assertTrue(afterJoin.log().stream().anyMatch(e -> e.kind() == CombatLogKind.JOIN
                && joinerId.equals(e.actorId()) && "side=third".equals(e.detail())));
        assertEquals(afterAction.roundNo(), afterJoin.roundNo(), "中途加入不改变当前 round");
        assertEquals(1, afterJoin.activeTurnIndex(), "中途加入不改变当前行动者");

        long rev = afterJoin.revision();
        CombatState s1 = combatCommitService.execute(new DamageCommand(heroId, enemyId, 999), rev++);
        CombatState s2 = combatCommitService.execute(new DamageCommand(heroId, enemy2Id, 999), rev++);
        assertEquals(0, s1.combatant(enemyId).orElseThrow().currentHp());
        assertEquals(0, s2.combatant(enemy2Id).orElseThrow().currentHp());
        assertThrows(IllegalStateException.class, () -> combatLoopService.finishCombat(s2.revision()),
                "第三阵营仍活跃时战斗不得结束");
        CombatState s3 = combatCommitService.execute(new DamageCommand(heroId, joinerId, 999), rev);
        assertEquals(0, s3.combatant(joinerId).orElseThrow().currentHp());

        CombatOutcome outcome = combatLoopService.finishCombat(s3.revision());
        assertEquals("initiator", outcome.winningSideId());
        assertTrue(outcome.eliminatedSideIds().containsAll(List.of("target", "third")));
        assertEquals(3, outcome.defeatedActorIds().size(), "败者包含两名 target 与中途加入者");
        assertTrue(outcome.defeatedActorIds().containsAll(List.of(enemyId, enemy2Id, joinerId)));

        SaveState finished = saveStateStore.find(TurnPipeline.SLOT).orElseThrow();
        SaveStateData finishedData = SaveStateData.of(finished);
        assertEquals(1, finishedData.turnNo(), "整场战斗结束只推进一次外层 turnNo");
        assertEquals(GameMode.STORY, finishedData.gameSession().mode());
        assertNull(finishedData.combatState());
        assertTrue(actorStore.findById(enemyId).map(a -> ActorData.of(a).combatProfile().currentHp() == 0).orElse(false));
        assertTrue(actorStore.findById(joinerId).map(a -> ActorData.of(a).combatProfile().currentHp() == 0).orElse(false));
        assertTrue(actorStore.findById(heroId).map(a -> ActorData.of(a).combatProfile().currentHp() > 0).orElse(false));
        assertTrue(finishedData.lastNarration().contains("战斗结束"), "战斗结果应记为最近回合叙事");
        assertEquals(1, finishedData.recentTurnEntries().size());
        assertEquals("战斗结算", finishedData.recentTurnEntries().get(0).input());
        assertEquals(finishedData.lastNarration(), finishedData.recentTurnEntries().get(0).narration());

        assertEquals(1, eventStore.count());
        assertEquals(5, eventStore.findAllEventActors().size());
        assertEquals(5, memoryStore.count());
        assertEquals(1, snapshotService.info().get("currentTurn"));
        assertEquals(1, snapshotService.info().get("availableSteps"));

        Map<String, Object> rolledBack = pipeline.rollback(1);
        assertEquals(0, rolledBack.get("turnNo"));
        SaveState restored = saveStateStore.find(TurnPipeline.SLOT).orElseThrow();
        SaveStateData restoredData = SaveStateData.of(restored);
        assertEquals(0, restoredData.turnNo());
        assertEquals(GameMode.STORY, restoredData.gameSession().mode());
        assertNull(restoredData.combatState());
        assertEquals(0, eventStore.count(), "回滚整场战斗应撤销战斗事件");
        assertEquals(0, memoryStore.count(), "回滚整场战斗应撤销战斗记忆");
        List<Actor> restoredActors = actorStore.findAll();
        assertTrue(restoredActors.stream().filter(a -> a.getKind() == ActorKind.INDIVIDUAL)
                .noneMatch(CombatLoopIntegrationTest::hasCombatProfile), "回滚整个战斗应恢复战前 HP/状态");
    }

    @Test
    void finishCombatSettlesElapsedMinutesAndFiresDueWorldEvents() {
        SaveState initial = saveStateStore.find(TurnPipeline.SLOT).orElseThrow();
        String heroId = initial.getPlayerId();
        String enemyId = actorStore.findByKind(ActorKind.INDIVIDUAL).stream()
                .map(Actor::getId).filter(id -> !id.equals(heroId)).findFirst().orElseThrow();
        int baseTotal = initial.getDay() * 1440 + initial.getHour() * 60 + initial.getMinute();
        SaveStateData initialData = SaveStateData.of(initial);
        Map<String, Object> dueEvent = new java.util.LinkedHashMap<>();
        dueEvent.put("id", "se_due");
        dueEvent.put("event", "战斗钟声");
        dueEvent.put("notice", "");
        dueEvent.put("dueTotalMinutes", baseTotal + 1);
        dueEvent.put("visible", true);
        dueEvent.put("witnessedBy", List.of(heroId));
        dueEvent.put("status", "pending");
        initialData.scheduledEvents(List.of(dueEvent));
        saveStateStore.save(initial);

        CombatState started = combatLoopService.startCombat(List.of(
                new CombatantSetup(heroId, "allies"), new CombatantSetup(enemyId, "enemies")));
        CombatState t1 = combatCommitService.execute(new AdvanceTurnCommand(), started.revision());
        CombatState t2 = combatCommitService.execute(new AdvanceTurnCommand(), t1.revision());
        assertEquals(2, t2.roundNo());
        assertEquals(1, t2.elapsedMinutes(), "走完一圈抽象回合累计 1 分钟");
        CombatState ended = combatCommitService.execute(new DamageCommand(heroId, enemyId, 999), t2.revision());

        CombatOutcome outcome = combatLoopService.finishCombat(ended.revision());
        assertEquals(1, outcome.elapsedMinutes());
        SaveState finished = saveStateStore.find(TurnPipeline.SLOT).orElseThrow();
        int finishedTotal = finished.getDay() * 1440 + finished.getHour() * 60 + finished.getMinute();
        assertEquals(baseTotal + 1, finishedTotal, "战斗内部 elapsedMinutes 应结算到世界时钟");
        SaveStateData finishedData = SaveStateData.of(finished);
        assertEquals(1, finishedData.turnNo());
        assertTrue(finishedData.scheduledNotices().stream().anyMatch(n -> n.contains("战斗钟声")),
                "战斗结束时到期的定时事件应统一触发");
        assertTrue(eventStore.findAll().stream().anyMatch(e -> e.getSummary().contains("战斗钟声")));
        assertTrue(eventStore.findAll().stream().anyMatch(e -> e.getSummary().contains("战斗结束")
                        && e.getDay() * 1440 + e.getHour() * 60 + e.getMinute() == baseTotal + 1),
                "战斗结果事件应使用结算后的世界时间写入");
    }
}
