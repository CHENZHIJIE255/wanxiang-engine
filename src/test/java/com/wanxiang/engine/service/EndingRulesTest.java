package com.wanxiang.engine.service;

import com.wanxiang.engine.domain.arc.Arc;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.store.ArcStore;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EndingRulesTest {

    private static final String ARC_ID = "arc_test";
    private static final String PLAYER = "p_hero";

    private EndingResolver resolver() {
        Map<String, Object> data = new HashMap<>();
        data.put("threats", List.of(
                Map.of("name", "ThreatA", "steps", List.of("a1", "a2", "a3", "a4")),
                Map.of("name", "ThreatB", "steps", List.of("b1", "b2", "b3"))));
        data.put("endings", List.of(
                Map.of("id", "end_a", "match", "any", "rules", List.of(
                        Map.of("flag", "flag_a"),
                        Map.of("threat", "ThreatA", "completed", true))),
                Map.of("id", "end_b", "match", "any", "rules", List.of(
                        Map.of("flag", "flag_b"),
                        Map.of("threat", "ThreatB", "completed", true))),
                Map.of("id", "end_both", "match", "all", "rules", List.of(
                        Map.of("npc", "ThreatA", "in", List.of("captured")),
                        Map.of("npc", "ThreatB", "in", List.of("captured")))),
                Map.of("id", "end_mixed", "match", "all", "rules", List.of(
                        Map.of("npc", "ThreatA", "in", List.of("captured", "dead")),
                        Map.of("npc", "ThreatB", "in", List.of("captured", "dead"))))));
        Arc arc = Arc.builder().id(ARC_ID).title("Test").cause("cause").truth("truth")
                .status("ACTIVE").data(data).build();
        ArcStore arcStore = mock(ArcStore.class);
        when(arcStore.findArcById(ARC_ID)).thenReturn(Optional.of(arc));
        return new EndingResolver(arcStore);
    }

    private SaveState st(Map<String, Object> data) {
        return SaveState.builder().slot("test").day(1).hour(8).minute(0)
                .locationId("loc_test").playerId(PLAYER).data(new HashMap<>(data)).build();
    }

    @Test void flagABeatsCaptured() {
        assertEquals("end_a", resolver().deriveEnding(ARC_ID, st(Map.of("flags", Map.of("flag_a", true)))));
    }

    @Test void flagBGivesEndB() {
        assertEquals("end_b", resolver().deriveEnding(ARC_ID, st(Map.of("flags", Map.of("flag_b", true)))));
    }

    @Test void bothCapturedGivesBothEnding() {
        Map<String, Object> status = Map.of("ThreatA", "captured", "ThreatB", "captured");
        assertEquals("end_both", resolver().deriveEnding(ARC_ID, st(Map.of("npcStatus", status))));
    }

    @Test void capturedAndDeadGivesMixedEnding() {
        Map<String, Object> status = Map.of("ThreatA", "captured", "ThreatB", "dead");
        assertEquals("end_mixed", resolver().deriveEnding(ARC_ID, st(Map.of("npcStatus", status))));
    }

    @Test void capturedAndLeftGivesNoEnding() {
        Map<String, Object> status = Map.of("ThreatA", "captured", "ThreatB", "left");
        assertNull(resolver().deriveEnding(ARC_ID, st(Map.of("npcStatus", status))));
    }

    @Test void nothingHappenedNoEnding() {
        assertNull(resolver().deriveEnding(ARC_ID, st(Map.of())));
    }

    @Test void threatACompletedGivesEndA() {
        Map<String, Object> prog = Map.of("ThreatA", Map.of("step", 4, "minutes", 0));
        assertEquals("end_a", resolver().deriveEnding(ARC_ID, st(Map.of("threatProgress", prog))));
    }

    @Test void threatBCompletedGivesEndB() {
        Map<String, Object> prog = Map.of("ThreatB", Map.of("step", 3, "minutes", 0));
        assertEquals("end_b", resolver().deriveEnding(ARC_ID, st(Map.of("threatProgress", prog))));
    }

    @Test void priorityEndingOrderWins() {
        Map<String, Object> data = new HashMap<>();
        data.put("flags", Map.of("flag_a", true));
        data.put("npcStatus", Map.of("ThreatA", "captured", "ThreatB", "captured"));
        assertEquals("end_a", resolver().deriveEnding(ARC_ID, st(data)));
    }

    @Test void endingFlagEvidenceRequirements() {
        Map<String, Object> data = new HashMap<>();
        data.put("endings", List.of(Map.of("id", "end_ev", "match", "any", "rules", List.of(
                Map.of("flag", "flag_ev",
                        "evidenceAll", List.of(List.of("brief", "box"), List.of("deliver", "hand")))))));
        Arc arc = Arc.builder().id("arc_ev").title("Test").cause("cause").truth("truth")
                .status("ACTIVE").data(data).build();
        ArcStore arcStore = mock(ArcStore.class);
        when(arcStore.findArcById("arc_ev")).thenReturn(Optional.of(arc));
        EndingResolver r = new EndingResolver(arcStore);
        assertTrue(r.supportedFlags("arc_ev", List.of("flag_ev"), "player took the brief and handed it over").contains("flag_ev"));
        assertFalse(r.supportedFlags("arc_ev", List.of("flag_ev"), "player filled out paperwork").contains("flag_ev"));
        assertTrue(r.supportedFlags("arc_ev", List.of("other_flag"), "").contains("other_flag"));
    }

    @Test void bothLeftGivesNoEnding() {
        Map<String, Object> status = Map.of("ThreatA", "left", "ThreatB", "left");
        assertNull(resolver().deriveEnding(ARC_ID, st(Map.of("npcStatus", status))));
    }
}
