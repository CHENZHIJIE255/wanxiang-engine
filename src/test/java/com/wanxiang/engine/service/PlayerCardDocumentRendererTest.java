package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.service.player.PlayerCardDocumentRenderer;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PlayerCardDocumentRendererTest {

    private final ObjectMapper om = new ObjectMapper();
    private final PlayerCardDocumentRenderer renderer = new PlayerCardDocumentRenderer(om);

    @Test
    void rendersExistingNewFormatCardFromValidatedFields() throws Exception {
        Map<String, Object> existing = new LinkedHashMap<>();
        existing.put("publicInfo", Map.of("role", "old"));
        existing.put("secretInfo", Map.of("trueName", "old"));
        existing.put("relations", List.of(Map.of("subject", "x")));
        existing.put("impressions", Map.of("x", Map.of()));
        existing.put("publicName", "old");
        existing.put("stats", Map.of("hp", 80, "stability", 90));
        existing.put("motives", Map.of("current", Map.of("text", "old goal", "weight", 70)));

        var result = renderer.renderExistingCard(new PlayerCardDocumentRenderer.ExistingCardInput(
                "c_hero", "安娜", "记者", "", "29", "灰大衣", "查清真相",
                List.of("推理"), List.of("笔记本", "手枪"), List.of("不伤无辜"),
                "安娜（记者）", "记者", "德语", List.of("记者证"),
                true, existing, null));

        assertEquals("c_hero", result.card().path("id").asText());
        assertEquals("安娜", result.card().path("name").asText());
        assertEquals("INDIVIDUAL", result.card().path("kind").asText());
        assertEquals("PLAYER", result.card().path("control").asText());
        JsonNode data = result.data();
        assertFalse(data.has("publicInfo"));
        assertFalse(data.has("secretInfo"));
        assertFalse(data.has("relations"));
        assertFalse(data.has("impressions"));
        assertFalse(data.has("publicName"));
        assertFalse(data.has("gender"));
        assertEquals("记者", data.path("role").asText());
        assertEquals("29", data.path("age").asText());
        assertEquals("灰大衣", data.path("appearance").asText());
        assertEquals("查清真相", data.path("motives").path("current").path("text").asText());
        assertEquals(70, data.path("motives").path("current").path("weight").asInt());
        assertEquals("推理", data.path("abilities").get(0).asText());
        assertEquals("i_custom_1", data.path("items").get(0).path("id").asText());
        assertEquals("笔记本", data.path("items").get(0).path("name").asText());
        assertEquals("手枪", data.path("items").get(1).path("name").asText());
        assertEquals("不伤无辜", data.path("constraints").get(0).asText());
        assertEquals("安娜（记者）", data.path("cover").path("name").asText());
        assertEquals("德语", data.path("cover").path("language").asText());
        assertEquals("记者证", data.path("cover").path("documents").get(0).asText());
        assertEquals(List.of("安娜", "安娜（记者）"), om.convertValue(data.path("aliases"), List.class));
        assertTrue(data.path("known").asBoolean());
        assertEquals(80, data.path("stats").path("hp").asInt());
        assertEquals("安娜", result.coverPublicName());
        assertTrue(renderer.prettyJson(result.card()).endsWith("\n"));
    }

    @Test
    void rendersExistingLegacyCardPreservingUnknownFields() {
        ObjectNode legacy = om.createObjectNode();
        legacy.put("legacyField", "keep-me");
        legacy.putObject("data").put("custom", "value");
        var result = renderer.renderExistingCard(new PlayerCardDocumentRenderer.ExistingCardInput(
                "c_hero", "新名", "侦探", "female", "30", "外套", "",
                List.of(), List.of("放大镜"), List.of(),
                "", "职员", "英语", List.of(),
                false, Map.of(), legacy));

        assertEquals("keep-me", result.card().path("legacyField").asText());
        assertEquals("value", result.data().path("custom").asText());
        assertEquals("新名", result.card().path("name").asText());
        assertEquals("female", result.data().path("gender").asText());
        assertEquals("侦探", result.data().path("role").asText());
        assertEquals("放大镜", result.data().path("items").get(0).path("name").asText());
        assertTrue(result.data().path("stats").path("stability").isNumber());
        assertEquals(List.of("新名"), om.convertValue(result.data().path("aliases"), List.class));
    }

    @Test
    void rendersNewProtagonistDocumentsAndActorData() throws Exception {
        List<Map<String, Object>> secrets = List.of(Map.of(
                "id", "s1", "text", "其实是贵族", "keywords", List.of("贵族"), "knownBy", List.of("c_new")));
        List<Map<String, Object>> beliefs = List.of(Map.of(
                "text", "世界是真实的", "layer", "CORE_WORLDVIEW", "certainty", 0.8,
                "truthValue", "TRUE", "source", "childhood", "falsifiable", true));
        List<Map<String, Object>> relations = List.of(Map.of(
                "source", "seed", "observer", "c_new", "subject", "c_bob", "topic", "about_other",
                "knownAs", "Bob", "knowsIdentity", false, "attitude", "friendly", "text", "", "how", ""));
        Map<String, Object> existingData = new LinkedHashMap<>();
        existingData.put("relations", List.of(Map.of("subject", "old")));
        existingData.put("impressions", Map.of("old", Map.of()));

        var input = new PlayerCardDocumentRenderer.NewProtagonistInput(
                "c_new", "林岚", "侦探", "", "林岚", "侦探", "r_room", List.of(),
                "female", "27", "风衣", "安娜（记者）", "记者", "德语", List.of("记者证"),
                "查清真相", 60.0, "守护城市", 100.0, "找出凶手", 90.0,
                List.of("推理", "潜行"), List.of("不伤无辜"),
                List.of(Map.of("name", "笔记本", "count", 2, "worldItem", "notebook"), Map.of("name", "手枪", "count", 1)),
                Map.of("hp", 100.0, "stability", 95.0), secrets, beliefs, relations,
                "背景", "示例", existingData);
        var result = renderer.renderNewProtagonist(input);

        assertEquals("c_new", result.pub().path("id").asText());
        assertEquals("林岚", result.pub().path("name").asText());
        assertEquals("安娜", result.pub().path("publicName").asText());
        assertEquals("PLAYER", result.pub().path("control").asText());
        assertEquals("r_room", result.pub().path("data").path("regionId").asText());
        assertEquals(List.of("林岚", "安娜（记者）", "安娜"), om.convertValue(result.pub().path("data").path("aliases"), List.class));
        assertEquals("安娜（记者）", result.pub().path("data").path("cover").path("name").asText());
        assertEquals("记者证", result.pub().path("data").path("cover").path("documents").get(0).asText());

        assertEquals("林岚", result.sec().path("trueName").asText());
        assertEquals("侦探", result.sec().path("trueIdentity").asText());
        JsonNode sd = result.sec().path("data");
        assertEquals("背景", sd.path("persona").asText());
        assertEquals("示例", sd.path("examples").asText());
        assertEquals("s1", sd.path("secrets").get(0).path("id").asText());
        assertEquals("贵族", sd.path("secrets").get(0).path("keywords").get(0).asText());
        assertEquals(2, sd.path("items").get(0).path("count").asInt());
        assertEquals("notebook", sd.path("items").get(0).path("worldItem").asText());
        assertFalse(sd.path("items").get(1).has("count"));
        assertEquals("查清真相", sd.path("motives").path("current").path("text").asText());
        assertEquals(60.0, sd.path("motives").path("current").path("weight").asDouble());
        assertEquals("守护城市", sd.path("motives").path("ultimate").path("text").asText());
        assertEquals("找出凶手", sd.path("motives").path("arc").path("text").asText());
        assertEquals("不伤无辜", sd.path("constraints").get(0).asText());
        assertEquals("世界是真实的", result.sec().path("beliefs").get(0).path("text").asText());
        assertEquals(1, result.relationsJsonl().lines().count());

        assertEquals("安娜", result.publicName());
        assertEquals("林岚", result.trueName());
        assertEquals("侦探", result.trueIdentity());
        Map<String, Object> data = result.newActorData();
        assertEquals("安娜", data.get("publicName"));
        assertEquals("林岚", data.get("trueName"));
        assertEquals("侦探", data.get("trueIdentity"));
        assertTrue(data.get("publicInfo") instanceof Map<?, ?>);
        assertTrue(data.get("secretInfo") instanceof Map<?, ?>);
        assertEquals(1, ((List<?>) data.get("relations")).size());
        assertEquals(1, ((List<?>) data.get("initialRelations")).size());
        assertTrue(data.get("impressions") instanceof Map<?, ?>);
        assertFalse(data.containsKey("agenda"));
        assertEquals("r_room", data.get("regionId"));
    }

    @Test
    void explicitPublicNameAndAliasesOverrideDerivedValues() throws Exception {
        var input = new PlayerCardDocumentRenderer.NewProtagonistInput(
                "c_new", "林岚", "侦探", "露西", "林岚", "侦探", "", List.of("Lynn", "林"),
                "", "", "", "安娜（记者）", "", "", List.of(),
                "", 50.0, "", 100.0, "", 90.0,
                List.of(), List.of(), List.of(), Map.of(), List.of(), List.of(), List.of(), "背景", "", null);
        var result = renderer.renderNewProtagonist(input);
        assertEquals("露西", result.publicName());
        assertEquals("露西", result.pub().path("publicName").asText());
        assertEquals(List.of("Lynn", "林"), om.convertValue(result.pub().path("data").path("aliases"), List.class));
        assertFalse(result.sec().path("data").has("motives"));
    }
}
