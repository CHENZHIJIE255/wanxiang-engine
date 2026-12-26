package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.combat.CombatActionRequest;
import com.wanxiang.engine.domain.combat.CombatJoinProposal;
import com.wanxiang.engine.domain.combat.CombatLegalAction;
import com.wanxiang.engine.domain.combat.CombatLegalActions;
import com.wanxiang.engine.domain.combat.CombatOutcome;
import com.wanxiang.engine.domain.combat.CombatStartProposal;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatantSetup;
import com.wanxiang.engine.domain.combat.CombatantState;
import com.wanxiang.engine.domain.combat.JoinCombatCommand;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.state.GameSessionState;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.IdGen;
import com.wanxiang.engine.service.session.GameSessionService;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.turn.TurnSnapshotService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CombatLoopServiceTest {

    private final Map<String, Actor> actors = new LinkedHashMap<>();
    private GameSessionService gameSessionService;
    private CombatCommitService combatCommitService;
    private CombatActionResolver actionResolver;
    private CombatAiService aiService;
    private CombatCandidateService candidateService;
    private CombatMemoryService memoryService;
    private SaveStateStore saveStateStore;
    private TurnSnapshotService snapshotService;
    private CombatLoopService service;
    private AtomicReference<CombatState> started;

    @BeforeEach
    void setUp() {
        actors.put("c_hero", Actor.builder().id("c_hero").name("沈砚").kind(ActorKind.INDIVIDUAL)
                .data(new LinkedHashMap<>(Map.of("stats", Map.of("hp", 10, "magical", 6)))).build());
        actors.put("c_enemy", Actor.builder().id("c_enemy").name("敌人").kind(ActorKind.INDIVIDUAL)
                .data(new LinkedHashMap<>(Map.of("stats", Map.of("hp", 8)))).build());
        actors.put("c_ally", Actor.builder().id("c_ally").name("阿岚").kind(ActorKind.INDIVIDUAL)
                .data(new LinkedHashMap<>(Map.of("stats", Map.of("hp", 7, "agility", 3)))).build());
        actors.put("c_dead", Actor.builder().id("c_dead").name("倒地者").kind(ActorKind.INDIVIDUAL)
                .data(new LinkedHashMap<>(Map.of("combatProfile",
                        Map.of("currentHp", 0, "maxHp", 10, "statusIds", List.of("dead"))))).build());

        ActorStore actorStore = mock(ActorStore.class);
        when(actorStore.findById(any(String.class))).thenAnswer(inv -> Optional.ofNullable(actors.get(inv.getArgument(0))));
        gameSessionService = mock(GameSessionService.class);
        started = new AtomicReference<>();
        when(gameSessionService.startCombat(any(CombatState.class))).thenAnswer(inv -> {
            started.set(inv.getArgument(0));
            return GameSessionState.story().enterCombat("enc_1");
        });
        combatCommitService = mock(CombatCommitService.class);
        actionResolver = mock(CombatActionResolver.class);
        aiService = mock(CombatAiService.class);
        candidateService = mock(CombatCandidateService.class);
        memoryService = mock(CombatMemoryService.class);
        snapshotService = mock(TurnSnapshotService.class);
        saveStateStore = mock(SaveStateStore.class);
        IdGen idGen = mock(IdGen.class);
        when(idGen.next("enc")).thenReturn("enc_1");
        service = new CombatLoopService(actorStore, saveStateStore, gameSessionService,
                combatCommitService, actionResolver, aiService, candidateService, memoryService,
                snapshotService, idGen);
    }

    @Test
    void startCombatBuildsCombatantsFromLongTermActorState() {
        CombatState state = service.startCombat(List.of(
                new CombatantSetup("c_hero", "allies"),
                new CombatantSetup("c_enemy", "enemies")));

        assertEquals("enc_1", state.encounterId());
        assertEquals(1, state.roundNo());
        assertEquals(List.of("c_hero", "c_enemy"), state.turnOrder());
        assertEquals(10, state.combatant("c_hero").orElseThrow().currentHp());
        assertEquals(8, state.combatant("c_enemy").orElseThrow().maxHp());
        assertEquals(6, state.combatant("c_hero").orElseThrow().stats().require("magical"));
        assertSame(state, started.get());
        verify(gameSessionService).startCombat(any(CombatState.class));
    }

    @Test
    void startCombatValidatesParticipantsSidesAndActorState() {
        assertThrows(IllegalArgumentException.class, () -> service.startCombat(List.of()));
        assertThrows(IllegalArgumentException.class, () -> service.startCombat(List.of(
                new CombatantSetup("c_hero", "allies"))));
        assertThrows(IllegalArgumentException.class, () -> service.startCombat(List.of(
                new CombatantSetup("c_hero", "allies"),
                new CombatantSetup("c_hero", "enemies"))));
        assertThrows(IllegalArgumentException.class, () -> service.startCombat(List.of(
                new CombatantSetup("missing", "allies"),
                new CombatantSetup("c_enemy", "enemies"))));
        assertThrows(IllegalArgumentException.class, () -> service.startCombat(List.of(
                new CombatantSetup("c_hero", "allies"),
                new CombatantSetup("c_enemy", "allies"))));
        assertThrows(IllegalStateException.class, () -> service.startCombat(List.of(
                new CombatantSetup("c_dead", "allies"),
                new CombatantSetup("c_enemy", "enemies"))));
    }

    @Test
    void startsCombatFromPlayerOrAiProposalWithSidesAndAllies() {
        CombatStartProposal proposal = new CombatStartProposal("c_hero", List.of("c_enemy"),
                List.of(), List.of(), "对方先动手");
        CombatState state = service.startCombat(proposal);
        assertEquals(List.of("c_hero", "c_enemy"), state.turnOrder());
        assertEquals("initiator", state.combatant("c_hero").orElseThrow().side());
        assertEquals("target", state.combatant("c_enemy").orElseThrow().side());
        assertEquals(10, state.combatant("c_hero").orElseThrow().currentHp());

        assertThrows(IllegalArgumentException.class,
                () -> new CombatStartProposal("c_hero", List.of(), List.of(), List.of(), ""));
        assertThrows(IllegalArgumentException.class,
                () -> new CombatStartProposal("c_hero", List.of("c_hero"), List.of(), List.of(), ""));
        assertThrows(IllegalArgumentException.class,
                () -> new CombatStartProposal("c_hero", List.of("c_enemy"), List.of("c_enemy"), List.of(), ""));
    }

    @Test
    void joinsCombatMidEncounterFromLongTermActorState() {
        CombatState joined = new CombatState("enc_1", 1, List.of("c_hero", "c_enemy", "c_ally"), 0,
                List.of(
                        new CombatantState("c_hero", "沈砚", "allies", 10, 10, List.of()),
                        new CombatantState("c_enemy", "敌人", "enemies", 8, 8, List.of()),
                        new CombatantState("c_ally", "阿岚", "allies", 7, 7, List.of())),
                0, 3L, List.of());
        when(combatCommitService.execute(any(JoinCombatCommand.class), anyLong())).thenReturn(joined);

        CombatState result = service.joinCombat(new CombatJoinProposal("c_ally", "allies"), 2L);
        assertSame(joined, result);
        ArgumentCaptor<JoinCombatCommand> captor = ArgumentCaptor.forClass(JoinCombatCommand.class);
        verify(combatCommitService).execute(captor.capture(), org.mockito.ArgumentMatchers.eq(2L));
        CombatantState combatant = captor.getValue().combatant();
        assertEquals("c_ally", combatant.actorId());
        assertEquals("allies", combatant.side());
        assertEquals(7, combatant.currentHp());
        assertEquals(7, combatant.maxHp());
        assertEquals(3, combatant.stats().require("agility"));

        assertThrows(IllegalArgumentException.class, () -> service.joinCombat(null, 2L));
        assertThrows(IllegalArgumentException.class, () -> new CombatJoinProposal("", "allies"));
        assertThrows(IllegalArgumentException.class, () -> new CombatJoinProposal("c_ally", " "));
        assertThrows(IllegalStateException.class, () -> service.joinCombat(new CombatJoinProposal("c_dead", "allies"), 2L));
    }

    @Test
    void delegatesActionAndFinishToCombatCommitService() {
        CombatState committed = new CombatState("enc_1", 1, List.of("c_hero"), 0,
                List.of(new CombatantState("c_hero", "沈砚", "allies", 10, 10, List.of())),
                0, 1L, List.of());
        when(combatCommitService.submitAction(any(CombatActionRequest.class), anyLong())).thenReturn(committed);
        CombatState action = service.submitAction(new CombatActionRequest("c_hero", "defend", List.of()), 0);
        assertSame(committed, action);

        CombatState ended = new CombatState("enc_1", 2, List.of("c_hero", "c_enemy"), 0,
                List.of(
                        new CombatantState("c_hero", "沈砚", "allies", 10, 10, List.of()),
                        new CombatantState("c_enemy", "敌人", "enemies", 0, 8, List.of())),
                0, 1L, List.of());
        SaveState saved = saveStateWithCombat(ended);
        when(saveStateStore.find(com.wanxiang.engine.service.turn.TurnPipeline.SLOT))
                .thenReturn(Optional.of(saved));
        CombatOutcome outcome = new CombatOutcome("enc_1", "allies", List.of("allies"), List.of("enemies"),
                List.of("c_hero"), List.of("c_enemy"), 2, 0, 3L);
        com.wanxiang.engine.domain.combat.CombatMemoryDraft draft = new com.wanxiang.engine.domain.combat.CombatMemoryDraft(
                "c_hero", "我打倒了敌人", "平静", 0.7, true);
        when(memoryService.generate(any(SaveState.class), any(CombatState.class),
                any(CombatOutcome.class))).thenReturn(List.of(draft));
        when(combatCommitService.finishCombat(1L, List.of(draft))).thenReturn(outcome);
        assertSame(outcome, service.finishCombat(1L));
        verify(memoryService).generate(any(SaveState.class), any(CombatState.class), any(CombatOutcome.class));
        verify(combatCommitService).finishCombat(1L, List.of(draft));
        verify(snapshotService).captureCurrentSnapshot();

        assertThrows(IllegalStateException.class, () -> service.finishCombat(0L), "过期 revision 不生成记忆/不提交");
    }

    @Test
    void exposesLegalActionsAndSubmitsAiChosenAction() {
        CombatState combat = new CombatState("enc_1", 1, List.of("c_hero", "c_enemy"), 0,
                List.of(
                        new CombatantState("c_hero", "沈砚", "allies", 10, 10, List.of()),
                        new CombatantState("c_enemy", "敌人", "enemies", 8, 8, List.of())),
                0, 2L, List.of());
        when(saveStateStore.find(com.wanxiang.engine.service.turn.TurnPipeline.SLOT))
                .thenReturn(Optional.of(saveStateWithCombat(combat)));
        when(actionResolver.legalActions(combat)).thenReturn(List.of(
                new CombatLegalAction(CombatActionCatalog.BASIC_ATTACK, "基础攻击",
                        com.wanxiang.engine.domain.combat.ActionTargetMode.SINGLE_OPPONENT, List.of("c_enemy"))));

        Optional<CombatLegalActions> options = service.legalActions();
        assertTrue(options.isPresent());
        assertEquals("c_hero", options.get().actorId());
        assertEquals(1, options.get().actions().size());
        assertEquals(List.of("c_enemy"), options.get().actions().get(0).legalTargetIds());

        CombatActionRequest chosen = new CombatActionRequest("c_hero", CombatActionCatalog.BASIC_ATTACK, List.of("c_enemy"));
        when(aiService.chooseAction(any(SaveState.class), org.mockito.ArgumentMatchers.eq(combat))).thenReturn(chosen);
        when(combatCommitService.submitAction(chosen, 2L)).thenReturn(combat.withRevision(3L));
        assertEquals(3L, service.autoAction(2L).revision());
        verify(aiService).chooseAction(any(SaveState.class), org.mockito.ArgumentMatchers.eq(combat));

        when(saveStateStore.find(com.wanxiang.engine.service.turn.TurnPipeline.SLOT))
                .thenReturn(Optional.of(SaveState.builder().slot("slot1").data(new LinkedHashMap<>()).build()));
        assertTrue(service.legalActions().isEmpty());
        assertThrows(IllegalStateException.class, () -> service.autoAction(0L));
    }

    private static SaveState saveStateWithCombat(CombatState combat) {
        SaveState state = SaveState.builder().slot("slot1").day(1).hour(8).minute(0)
                .locationId("r_home").playerId("c_hero").data(new LinkedHashMap<>()).build();
        SaveStateData data = SaveStateData.of(state);
        data.gameSession(GameSessionState.story().enterCombat(combat.encounterId()));
        data.combatState(combat);
        return state;
    }
}
