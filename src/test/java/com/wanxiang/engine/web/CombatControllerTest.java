package com.wanxiang.engine.web;

import com.wanxiang.engine.domain.combat.ActionTargetMode;
import com.wanxiang.engine.domain.combat.CombatActionRequest;
import com.wanxiang.engine.domain.combat.CombatCandidate;
import com.wanxiang.engine.domain.combat.CombatCandidates;
import com.wanxiang.engine.domain.combat.CombatJoinProposal;
import com.wanxiang.engine.domain.combat.CombatLegalAction;
import com.wanxiang.engine.domain.combat.CombatLegalActions;
import com.wanxiang.engine.domain.combat.CombatOutcome;
import com.wanxiang.engine.domain.combat.CombatStartProposal;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatantState;
import com.wanxiang.engine.service.combat.CombatLoopService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CombatControllerTest {

    @Test
    void exposesCurrentCombatAndMapsRequestsToCombatLoopService() {
        CombatLoopService loop = mock(CombatLoopService.class);
        CombatController controller = new CombatController(loop);
        CombatState state = new CombatState("enc_1", 1, List.of("c_hero"), 0,
                List.of(new CombatantState("c_hero", "沈砚", "initiator", 10, 10, List.of())),
                0, 1L, List.of());

        when(loop.currentCombatState()).thenReturn(Optional.empty());
        assertEquals(false, controller.state().get("active"));
        when(loop.currentCombatState()).thenReturn(Optional.of(state));
        assertEquals(true, controller.state().get("active"));
        assertSame(state, controller.state().get("combat"));

        CombatCandidates candidates = new CombatCandidates("c_hero", List.of(
                new CombatCandidate("c_hero", "沈砚", true, true, false)));
        when(loop.candidates()).thenReturn(candidates);
        assertSame(candidates, controller.candidates());

        when(loop.startCombat(any(CombatStartProposal.class))).thenReturn(state);
        assertEquals(state, controller.start(Map.of(
                "initiatorId", "c_hero",
                "targetIds", List.of("c_enemy"),
                "initiatorAllyIds", List.of("c_ally"))));
        ArgumentCaptor<CombatStartProposal> proposal = ArgumentCaptor.forClass(CombatStartProposal.class);
        verify(loop).startCombat(proposal.capture());
        assertEquals("c_hero", proposal.getValue().initiatorId());
        assertEquals(List.of("c_enemy"), proposal.getValue().targetIds());
        assertEquals(List.of("c_ally"), proposal.getValue().initiatorAllyIds());

        when(loop.submitAction(any(CombatActionRequest.class), eq(2L))).thenReturn(state);
        assertEquals(state, controller.action(Map.of(
                "actorId", "c_hero", "actionId", "basic_attack",
                "targetIds", List.of("c_enemy"), "expectedRevision", 2)));
        ArgumentCaptor<CombatActionRequest> request = ArgumentCaptor.forClass(CombatActionRequest.class);
        verify(loop).submitAction(request.capture(), eq(2L));
        assertEquals("basic_attack", request.getValue().actionId());

        CombatLegalActions legal = new CombatLegalActions("c_hero", List.of(
                new CombatLegalAction("basic_attack", "基础攻击", ActionTargetMode.SINGLE_OPPONENT, List.of("c_enemy"))));
        when(loop.legalActions()).thenReturn(Optional.empty());
        assertEquals(false, controller.legalActions().get("active"));
        when(loop.legalActions()).thenReturn(Optional.of(legal));
        Map<String, Object> legalView = controller.legalActions();
        assertEquals(true, legalView.get("active"));
        assertEquals("c_hero", legalView.get("actorId"));
        assertSame(legal.actions(), legalView.get("actions"));

        when(loop.autoAction(2L)).thenReturn(state);
        assertSame(state, controller.aiAction(Map.of("expectedRevision", 2)));
        assertThrows(IllegalArgumentException.class, () -> controller.aiAction(Map.of()));

        when(loop.joinCombat(any(CombatJoinProposal.class), eq(2L))).thenReturn(state);
        assertSame(state, controller.join(Map.of(
                "actorId", "c_ally", "side", "initiator", "expectedRevision", 2)));
        ArgumentCaptor<CombatJoinProposal> join = ArgumentCaptor.forClass(CombatJoinProposal.class);
        verify(loop).joinCombat(join.capture(), eq(2L));
        assertEquals("c_ally", join.getValue().actorId());
        assertEquals("initiator", join.getValue().side());
        assertThrows(IllegalArgumentException.class, () -> controller.join(Map.of("actorId", "c_ally")));

        CombatOutcome outcome = new CombatOutcome("enc_1", "initiator", List.of("initiator"), List.of("target"),
                List.of("c_hero"), List.of("c_enemy"), 2, 0, 3L);
        when(loop.finishCombat(2L)).thenReturn(outcome);
        assertSame(outcome, controller.finish(Map.of("expectedRevision", "2")));
        assertThrows(IllegalArgumentException.class, () -> controller.finish(Map.of()));
        assertThrows(IllegalArgumentException.class, () -> controller.action(Map.of("expectedRevision", 1)));
        assertThrows(IllegalArgumentException.class, () -> controller.start(Map.of(
                "initiatorId", "c_hero", "targetIds", "c_enemy")));
    }
}
