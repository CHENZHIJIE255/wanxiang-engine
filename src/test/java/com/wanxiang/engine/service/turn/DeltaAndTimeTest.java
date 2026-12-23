package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class DeltaAndTimeTest {

    private final ObjectMapper om = new ObjectMapper();

    @Test void factsNonEmptyValueOverridesRecorder() throws Exception {
        JsonNode story = om.readTree("{\"time\":\"+5m\",\"location\":\"酒馆\",\"flags\":{\"a\":true}}");
        JsonNode state = om.readTree("{\"time\":\"+15m\",\"location\":\"\",\"flags\":{}}");
        JsonNode out = TurnDeltas.merge(om, story, state);
        assertEquals("+15m", out.path("time").asText());
        assertEquals("酒馆", out.path("location").asText());
        assertEquals(true, out.path("flags").path("a").asBoolean());
    }

    @Test void factsEmptyValuesFallBackToRecorder() throws Exception {
        JsonNode story = om.readTree("{\"flags\":{\"met\":true},\"items\":[{\"name\":\"信封\",\"count\":1}]}");
        JsonNode state = om.readTree("{\"flags\":{},\"items\":[],\"location\":\"\"}");
        JsonNode out = TurnDeltas.merge(om, story, state);
        assertEquals(true, out.path("flags").path("met").asBoolean());
        assertEquals(1, out.path("items").size());
    }

    @Test void nullStoryUsesState() throws Exception {
        JsonNode out = TurnDeltas.merge(om, null, om.readTree("{\"time\":\"+20m\"}"));
        assertEquals("+20m", out.path("time").asText());
    }

    @Test void advanceTrueFromEitherLayerWins() throws Exception {
        JsonNode out1 = TurnDeltas.merge(om, om.readTree("{\"advance\":true}"), om.readTree("{\"advance\":false}"));
        assertEquals(true, out1.path("advance").asBoolean());
        JsonNode out2 = TurnDeltas.merge(om, om.readTree("{\"advance\":false}"), om.readTree("{\"advance\":true}"));
        assertEquals(true, out2.path("advance").asBoolean());
        JsonNode out3 = TurnDeltas.merge(om, om.readTree("{}"), om.readTree("{\"advance\":false}"));
        assertEquals(false, out3.path("advance").asBoolean());
    }

    @Test void reviewerPatchOnlyAcceptsWhitelistedFieldsAndMergesObjects() throws Exception {
        JsonNode deltas = om.readTree("{\"flags\":{\"a\":true,\"keep\":1},\"_agent_audit\":[\"original\"],\"new_facts\":[\"old\"]}");
        JsonNode patch = om.readTree("{\"flags\":{\"b\":true,\"a\":null},\"advance\":true,\"new_facts\":[\"f1\",\"f2\"],"
                + "\"not_allowed\":1,\"_agent_audit\":[\"hacked\"],\"intent_updates\":[{\"owner\":\"Ally\",\"status\":\"done\"}]}");
        com.fasterxml.jackson.databind.node.ObjectNode out = TurnDeltas.applyReviewerPatch(om, deltas, patch);
        assertEquals(true, out.path("flags").path("b").asBoolean());
        assertFalse(out.path("flags").has("a"), "null 值应删除对象键");
        assertEquals(1, out.path("flags").path("keep").asInt());
        assertEquals(true, out.path("advance").asBoolean());
        assertEquals(2, out.path("new_facts").size());
        assertEquals("original", out.path("_agent_audit").get(0).asText(), "审计字段只读不可 patch");
        assertFalse(out.has("not_allowed"));
        assertEquals("done", out.path("intent_updates").get(0).path("status").asText());
    }

    @Test void parseMinutesVariants() {
        assertEquals(10, TurnDeltas.parseMinutes(null));
        assertEquals(10, TurnDeltas.parseMinutes("no time"));
        assertEquals(15, TurnDeltas.parseMinutes("+15m"));
        assertEquals(30, TurnDeltas.parseMinutes("30分钟"));
        assertEquals(120, TurnDeltas.parseMinutes("+2h"));
        assertEquals(120, TurnDeltas.parseMinutes("2小时"));
        assertEquals(1440, TurnDeltas.parseMinutes("+1天"));
        assertEquals(10, TurnDeltas.parseMinutes("+0m"));
        assertEquals(720, TurnDeltas.parseMinutes("+99h"));
    }
}
