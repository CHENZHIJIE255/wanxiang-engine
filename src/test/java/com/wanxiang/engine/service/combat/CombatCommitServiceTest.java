package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.combat.CombatActionRequest;
import com.wanxiang.engine.domain.combat.CombatLogKind;
import com.wanxiang.engine.domain.combat.CombatOutcome;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatantState;
import com.wanxiang.engine.domain.combat.DamageCommand;
import com.wanxiang.engine.domain.combat.JoinCombatCommand;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.state.GameMode;
import com.wanxiang.engine.domain.state.GameSessionState;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.ClockService;
import com.wanxiang.engine.service.ScheduledEventService;
import com.wanxiang.engine.service.WorldIntentService;
import com.wanxiang.engine.service.coordination.ApplicationCoordinator;
import com.wanxiang.engine.service.rules.CheckLogStore;
import com.wanxiang.engine.service.rules.CheckService;
import com.wanxiang.engine.service.rules.DiceRoller;
import com.wanxiang.engine.service.rules.FormulaEvaluator;
import com.wanxiang.engine.service.rules.FunctionRegistry;
import com.wanxiang.engine.service.rules.RuleFormulaCompiler;
import com.wanxiang.engine.service.session.StateCommitService;
import com.wanxiang.engine.service.state.ActorData;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.state.SaveStateSchema;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.turn.TurnPipeline;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CombatCommitServiceTest {

    private SaveState state;
    private Actor heroActor;
    private Actor enemyActor;
    private CombatOutcomeApplier outcomeApplier;
    private ScheduledEventService scheduledEventService;
    private WorldIntentService worldIntentService;
    private CombatCommitService service;

    @BeforeEach
    void setUp() throws Exception {
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put(SaveStateSchema.VERSION_KEY, SaveStateSchema.CURRENT_VERSION);
        raw.put("turnNo", 4);
        state = SaveState.builder().slot(TurnPipeline.SLOT).day(1).hour(8).minute(0)
                .locationId("r_home").playerId("c_hero").data(raw).build();
        SaveStateData data = SaveStateData.of(state);
        data.gameSession(GameSessionState.story().enterCombat("enc_1"));
        data.combatState(new CombatState("enc_1", 1, List.of("c_hero", "c_enemy"), 0,
                List.of(
                        new CombatantState("c_hero", "沈砚", "ally", 10, 10, List.of()),
                        new CombatantState("c_enemy", "敌人", "enemy", 8, 8, List.of())),
                15, 0L, List.of()));

        SaveStateStore store = mock(SaveStateStore.class);
        when(store.find(TurnPipeline.SLOT)).thenAnswer(inv -> Optional.of(state));
        when(store.save(any(SaveState.class))).thenAnswer(inv -> {
            state = inv.getArgument(0);
            return state;
        });
        ApplicationCoordinator coordinator = mock(ApplicationCoordinator.class);
        when(coordinator.withTurnLock(any())).thenAnswer(inv -> ((Callable<?>) inv.getArgument(0)).call());
        when(coordinator.inTransaction(any())).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(0)).get());
        org.mockito.Mockito.doAnswer(inv -> {
            ((Runnable) inv.getArgument(0)).run();
            return null;
        }).when(coordinator).runWithTurnLock(any(Runnable.class));
        RandomGenerator random = mock(RandomGenerator.class);
        when(random.nextInt(20)).thenReturn(15);
        when(random.nextInt(6)).thenReturn(4);
        DiceRoller roller = new DiceRoller(random);
        FormulaEvaluator evaluator = new FormulaEvaluator(new FunctionRegistry(), roller);
        CombatActionResolver resolver = new CombatActionResolver(
                new CombatActionCatalog(), new CheckService(roller), evaluator,
                new CombatFormulaContextFactory(), new RuleFormulaCompiler());
        heroActor = Actor.builder().id("c_hero").name("沈砚").kind(ActorKind.INDIVIDUAL)
                .data(new LinkedHashMap<>(Map.of("stats", Map.of("hp", 10, "magical", 6)))).build();
        enemyActor = Actor.builder().id("c_enemy").name("敌人").kind(ActorKind.INDIVIDUAL)
                .data(new LinkedHashMap<>(Map.of("stats", Map.of("hp", 8)))).build();
        ActorStore actorStore = mock(ActorStore.class);
        when(actorStore.findById(any(String.class))).thenAnswer(inv -> {
            String id = inv.getArgument(0);
            if ("c_hero".equals(id)) return Optional.of(heroActor);
            if ("c_enemy".equals(id)) return Optional.of(enemyActor);
            return Optional.empty();
        });
        when(actorStore.save(any(Actor.class))).thenAnswer(inv -> inv.getArgument(0));
        outcomeApplier = mock(CombatOutcomeApplier.class);
        scheduledEventService = mock(ScheduledEventService.class);
        worldIntentService = mock(WorldIntentService.class);
        service = new CombatCommitService(store, new StateCommitService(store, coordinator),
                resolver, new CheckLogStore(), actorStore, outcomeApplier,
                new ClockService(), scheduledEventService, worldIntentService);
    }

    @Test
    void combatCommandsCommitAtomicallyWithRevisionFence() {
        CombatState committed = service.execute(new DamageCommand("c_hero", "c_enemy", 3), 0);
        assertEquals(5, committed.combatant("c_enemy").orElseThrow().currentHp());
        assertEquals(1, committed.revision());
        assertEquals(CombatLogKind.DAMAGE, committed.log().get(0).kind());
        assertEquals(4, SaveStateData.of(state).turnNo(), "战斗内部提交不推进外层 turnNo");

        assertThrows(IllegalStateException.class,
                () -> service.execute(new DamageCommand("c_hero", "c_enemy", 1), 0),
                "旧 revision 提交应被拒绝");
        assertEquals(5, SaveStateData.of(state).combatState().combatant("c_enemy").orElseThrow().currentHp());
        assertEquals(1, SaveStateData.of(state).combatState().revision());

        assertThrows(IllegalArgumentException.class,
                () -> service.execute(new DamageCommand("c_hero", "missing", 1), 1));
        assertEquals(1, SaveStateData.of(state).combatState().revision(), "失败转换不得推进 revision");

        CombatState joined = service.execute(
                new JoinCombatCommand(new CombatantState("c_ally", "阿岚", "ally", 6, 6, List.of())), 1);
        assertEquals(2, joined.revision());
        assertEquals(List.of("c_hero", "c_enemy", "c_ally"), joined.turnOrder());
        assertEquals(0, joined.activeTurnIndex());
        assertEquals(2, SaveStateData.of(state).combatState().revision());
    }

    @Test
    void submitActionResolvesCheckDamageAndAdvancesAtomically() {
        CombatState committed = service.submitAction(
                new CombatActionRequest("c_hero", CombatActionCatalog.BASIC_ATTACK, List.of("c_enemy")), 0);
        assertEquals(3, committed.combatant("c_enemy").orElseThrow().currentHp());
        assertEquals(1, committed.revision());
        assertEquals(1, committed.activeTurnIndex());
        assertEquals(1, SaveStateData.of(state).checkLog().size());
        assertTrue(SaveStateData.of(state).checkLog().get(0).success());
        assertEquals(16, SaveStateData.of(state).checkLog().get(0).total());
        assertEquals(4, SaveStateData.of(state).turnNo(), "行动提交不推进外层 turnNo");

        assertThrows(IllegalStateException.class,
                () -> service.submitAction(new CombatActionRequest("c_hero", CombatActionCatalog.BASIC_ATTACK, List.of("c_enemy")), 0));
        assertEquals(1, SaveStateData.of(state).checkLog().size(), "被拒绝的行动不得写 checkLog");
        assertEquals(1, SaveStateData.of(state).combatState().revision());

        assertThrows(IllegalStateException.class,
                () -> service.submitAction(new CombatActionRequest("c_hero", CombatActionCatalog.BASIC_ATTACK, List.of("c_enemy")), 1),
                "非当前行动者应被拒绝");
    }

    @Test
    void finishCombatRequiresEndConditionAndCommitsOuterStoryTurn() {
        assertThrows(IllegalStateException.class, () -> service.finishCombat(0),
                "战斗未结束时不得结算");
        assertEquals(4, SaveStateData.of(state).turnNo(), "被拒绝的结算不得推进 turnNo");
        assertEquals(GameMode.COMBAT, SaveStateData.of(state).gameMode());

        service.execute(new DamageCommand("c_hero", "c_enemy", 8), 0);
        CombatOutcome outcome = service.finishCombat(1);
        assertEquals("enc_1", outcome.encounterId());
        assertEquals("ally", outcome.winningSideId());
        assertEquals(List.of("enemy"), outcome.eliminatedSideIds());
        assertEquals(5, SaveStateData.of(state).turnNo(), "战斗结束只推进一次外层 turnNo");
        assertEquals(GameMode.STORY, SaveStateData.of(state).gameMode());
        assertEquals(2L, SaveStateData.of(state).gameSession().modeEpoch());
        assertNull(SaveStateData.of(state).combatState());
        assertEquals(10, ActorData.of(heroActor).combatProfile().currentHp(), "战后保留角色 HP");
        assertEquals(0, ActorData.of(enemyActor).combatProfile().currentHp(), "败者 HP 0 写回长期状态但不自动死亡");
        org.mockito.Mockito.verify(outcomeApplier).apply(any(SaveState.class), any(CombatOutcome.class),
                any(CombatState.class), org.mockito.ArgumentMatchers.eq(5),
                org.mockito.ArgumentMatchers.anyList());
        assertEquals(15, state.getMinute(), "战斗内部 elapsedMinutes 在结束提交时结算到世界时钟");
        org.mockito.Mockito.verify(worldIntentService).advanceThreats(state, 15);
        org.mockito.Mockito.verify(worldIntentService).advanceIntents(state, 15);
        org.mockito.Mockito.verify(scheduledEventService)
                .processDue(org.mockito.ArgumentMatchers.same(state), any(), org.mockito.ArgumentMatchers.eq(5));
    }
}
