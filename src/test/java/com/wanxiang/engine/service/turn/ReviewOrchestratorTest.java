package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ReviewOrchestratorTest {

    private final ObjectMapper om = new ObjectMapper();
    private final ReviewOrchestrator orchestrator = new ReviewOrchestrator(
            null, null, null, null, null, om, null, null, null, null, null, null);

    @Test
    void mergeReviewsPreservesBothGroupsViolationsHintsAndWhitelistedPatches() throws Exception {
        JsonNode narrative = om.readTree("""
                {"pass":true,"deltas_patch":{"flags":{"narrative_flag":true},"not_allowed":1},
                 "facts_patch":[{"index":0,"visible":"partial"}]}
                """);
        JsonNode knowledge = om.readTree("""
                {"pass":false,"violations":[{"rule":"R6","quote":"secret","reason":"leak"}],
                 "fix_hint":"remove leak","deltas_patch":{"memory_notes":{"Npc":{"note":"fixed"}}},
                 "facts_patch":[{"index":1,"perceived_by":["c_1"]}]}
                """);

        JsonNode merged = orchestrator.mergeReviews(narrative, knowledge);

        assertNotNull(merged);
        assertFalse(merged.path("pass").asBoolean(true), "any failed group should fail the merged review");
        assertEquals(1, merged.path("violations").size());
        assertEquals("R6", merged.path("violations").get(0).path("rule").asText());
        assertEquals("remove leak", merged.path("fix_hint").asText());
        assertEquals(true, merged.path("deltas_patch").path("flags").path("narrative_flag").asBoolean());
        assertEquals("fixed", merged.path("deltas_patch").path("memory_notes").path("Npc").path("note").asText());
        assertFalse(merged.path("deltas_patch").has("not_allowed"), "patch whitelist must stay enforced when merging");
        assertEquals(2, merged.path("facts_patch").size());
    }

    @Test
    void mergeReviewsFailsClosedWhenEitherRequiredGroupIsMissing() throws Exception {
        JsonNode pass = om.readTree("{\"pass\":true}");
        assertNull(orchestrator.mergeReviews(null, null));
        assertNull(orchestrator.mergeReviews(null, pass), "knowledge 组缺失时 narrative pass=true 不得放行");
        assertNull(orchestrator.mergeReviews(pass, null), "narrative 组缺失时不得放行");
        JsonNode merged = orchestrator.mergeReviews(pass, pass);
        assertNotNull(merged);
        assertTrue(merged.path("pass").asBoolean());
        assertFalse(merged.has("violations"));
    }
}
