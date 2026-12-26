package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.combat.CombatActionRequest;
import com.wanxiang.engine.domain.combat.CombatOutcome;
import com.wanxiang.engine.domain.combat.CombatStartProposal;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatantSetup;
import com.wanxiang.engine.domain.combat.CombatantState;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.state.GameSessionState;
import com.wanxiang.engine.service.IdGen;
import com.wanxiang.engine.service.session.GameSessionService;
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
    private TurnSnapshotService snapshotService;
    private CombatLoopService service;
    private AtomicReference<CombatState> started;

    @BeforeEach
    void setUp() {
        actors.put("c_hero", Actor.builder().id("c_hero").name("沈砚").kind(ActorKind.INDIVIDUAL)
                .data(new LinkedHashMap<>(Map.of("stats", Map.of("hp", 10, "magical", 6)))).build());
        actors.put("c_enemy", Actor.builder().id("c_enemy").name("敌人").kind(ActorKind.INDIVIDUAL)
                .data(new LinkedHashMap<>(Map.of("stats", Map.of("hp", 8)))).build());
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
        snapshotService = mock(TurnSnapshotService.class);
        SaveStateStore saveStateStore = mock(SaveStateStore.class);
        IdGen idGen = mock(IdGen.class);
        when(idGen.next("enc")).thenReturn("enc_1");
        service = new CombatLoopService(actorStore, saveStateStore, gameSessionService,
                combatCommitService, snapshotService, idGen);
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
    void delegatesActionAndFinishToCombatCommitService() {
        CombatState committed = new CombatState("enc_1", 1, List.of("c_hero"), 0,
                List.of(new CombatantState("c_hero", "沈砚", "allies", 10, 10, List.of())),
                0, 1L, List.of());
        when(combatCommitService.submitAction(any(CombatActionRequest.class), anyLong())).thenReturn(committed);
        CombatState action = service.submitAction(new CombatActionRequest("c_hero", "defend", List.of()), 0);
        assertSame(committed, action);

        CombatOutcome outcome = new CombatOutcome("enc_1", "allies", List.of("allies"), List.of("enemies"),
                List.of("c_hero"), List.of("c_enemy"), 2, 0, 3L);
        when(combatCommitService.finishCombat(1L)).thenReturn(outcome);
        assertSame(outcome, service.finishCombat(1L));
        verify(snapshotService).captureCurrentSnapshot();
    }
}
