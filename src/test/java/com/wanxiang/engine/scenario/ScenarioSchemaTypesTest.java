package com.wanxiang.engine.scenario;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.service.scenario.ScenarioValidator;
import com.wanxiang.engine.service.store.LocalFileStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 静态 JSON 契约类型化回归：固定结构 Bean、运行时 Map 形状、固定 extra 扩展位与未知字段校验。 */
class ScenarioSchemaTypesTest {

    private final ObjectMapper om = new ObjectMapper();
    private final LocalFileStore fs = new LocalFileStore();

    @Test
    void anchorAndReactionEffectsAreTypedAndRoundTripToRuntimeMapShape() throws Exception {
        WorldDef world = om.readValue("""
                {"anchors":[{"id":"an_1","day":2,"hour":16,"minute":30,"event":"钟声响起",
                  "missEffect":"错过钟声","visible":false,"witnessedBy":["c_hero"],"notice":"远处传来钟声",
                  "effects":{"flags":{"heard_bell":true,"guard_changed":true},"facts":["钟声改变守卫换班"],
                    "affinity":{"c_hero":1,"NPC Guard":-2},
                    "intents":[{"owner":"c_hero","goal":"调查钟楼","steps":["去钟楼","询问守夜人"],"hoursPerStep":2}],
                    "items":[{"name":"黄铜钥匙","count":2,"worldItem":"brass_key"}]}}],
                 "reactions":[{"id":"rx_1","once":false,
                   "when":{"flag":"heard_bell","equals":true,"eventContains":"钟声","eventContainsAny":["钟声","钟楼"]},
                   "effects":{"flags":{"bell_reacted":true},"facts":["钟楼进入警戒"],"affinity":{"NPC Guard":-1},
                     "intents":[{"owner":"c_hero","goal":"离开广场","steps":["撤离"]}],
                     "items":[{"name":"纸条","count":1}],"notice":"守卫开始巡逻"}}]}
                """, WorldDef.class);

        WorldDef.AnchorDef anchor = world.getAnchors().get(0);
        assertTrue(anchor.getUnknownFields().isEmpty());
        WorldDef.AnchorEffectsDef effects = anchor.getEffects();
        assertEquals(Map.of("heard_bell", true, "guard_changed", true), effects.getFlags());
        assertEquals(List.of("钟声改变守卫换班"), effects.getFacts());
        assertEquals(Map.of("c_hero", 1.0, "NPC Guard", -2.0), effects.getAffinity());
        assertEquals(1, effects.getIntents().size());
        assertEquals("c_hero", effects.getIntents().get(0).getOwner());
        assertEquals(List.of("去钟楼", "询问守夜人"), effects.getIntents().get(0).getSteps());
        assertEquals(2.0, effects.getIntents().get(0).getHoursPerStep());
        assertEquals("brass_key", effects.getItems().get(0).getWorldItem());
        assertEquals(2, effects.getItems().get(0).getCount());

        WorldDef.ReactionDef reaction = world.getReactions().get(0);
        assertTrue(reaction.getUnknownFields().isEmpty());
        assertFalse(reaction.isOnce());
        assertEquals("heard_bell", reaction.getWhen().getFlag());
        assertEquals(true, reaction.getWhen().getEquals());
        assertEquals(List.of("钟声", "钟楼"), reaction.getWhen().getEventContainsAny());
        assertEquals("守卫开始巡逻", reaction.getEffects().getNotice());
        assertEquals(List.of("撤离"), reaction.getEffects().getIntents().get(0).getSteps());

        Map<String, Object> anchorMap = om.convertValue(anchor, new TypeReference<>() {});
        assertFalse(anchorMap.containsKey("extra"), "空 extra 不应出现在运行时 Map");
        @SuppressWarnings("unchecked")
        Map<String, Object> anchorEffects = (Map<String, Object>) anchorMap.get("effects");
        assertEquals(Map.of("heard_bell", true, "guard_changed", true), anchorEffects.get("flags"));
        assertFalse(anchorEffects.containsKey("notice"), "anchor effects 不应序列化 reaction 专属字段");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> intents = (List<Map<String, Object>>) anchorEffects.get("intents");
        assertEquals("c_hero", intents.get(0).get("owner"));
        assertFalse(intents.get(0).containsKey("minutesPerStep"), "省略的可选字段不应出现在运行时 Map");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) anchorEffects.get("items");
        assertEquals("brass_key", items.get(0).get("worldItem"));

        Map<String, Object> reactionMap = om.convertValue(reaction, new TypeReference<>() {});
        assertEquals(false, reactionMap.get("once"));
        @SuppressWarnings("unchecked")
        Map<String, Object> reactionEffects = (Map<String, Object>) reactionMap.get("effects");
        assertEquals("守卫开始巡逻", reactionEffects.get("notice"));
        @SuppressWarnings("unchecked")
        Map<String, Object> reactionWhen = (Map<String, Object>) reactionMap.get("when");
        assertEquals(true, reactionWhen.get("equals"));
        assertEquals(List.of("钟声", "钟楼"), reactionWhen.get("eventContainsAny"));
    }

    @Test
    void endingRulesAreTypedAndKeepRuntimeMapShape() throws Exception {
        ArcDef arc = om.readValue("""
                {"id":"a_main","title":"Main","nodes":[],
                 "endings":[{"id":"e1","text":"Ending","rules":[
                   {"flag":"brief_delivered","equals":true,"hint":"delivered",
                    "evidenceAll":[["brief","box"],["deliver","hand"]],"evidenceAny":["handover"]},
                   {"npc":"Guard","in":["captured","dead"]},
                   {"threat":"Storm","completed":false}
                 ]}]}
                """, ArcDef.class);

        ArcDef.EndingDef ending = arc.getEndings().get(0);
        assertTrue(ending.getUnknownFields().isEmpty());
        assertEquals(3, ending.getRules().size());
        ArcDef.EndingRuleDef flagRule = ending.getRules().get(0);
        assertEquals("brief_delivered", flagRule.getFlag());
        assertEquals(true, flagRule.getEquals());
        assertEquals(List.of(List.of("brief", "box"), List.of("deliver", "hand")), flagRule.getEvidenceAll());
        assertEquals(List.of("handover"), flagRule.getEvidenceAny());
        assertEquals(List.of("captured", "dead"), ending.getRules().get(1).getInStatus());
        assertEquals(false, ending.getRules().get(2).getCompleted());

        Map<String, Object> endingMap = om.convertValue(ending, new TypeReference<>() {});
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rules = (List<Map<String, Object>>) endingMap.get("rules");
        assertEquals("brief_delivered", rules.get(0).get("flag"));
        assertEquals(List.of(List.of("brief", "box"), List.of("deliver", "hand")), rules.get(0).get("evidenceAll"));
        assertEquals(List.of("handover"), rules.get(0).get("evidenceAny"));
        assertEquals(List.of("captured", "dead"), rules.get(1).get("in"), "JSON 字段名必须保持 in");
        assertFalse(rules.get(1).containsKey("inStatus"));
        assertEquals(false, rules.get(2).get("completed"));
    }

    @Test
    void extraIsFixedExtensionSlotAndUnknownFieldsAreCapturedOnlyForValidation() throws Exception {
        ScenarioManifest manifest = om.readValue("""
                {"schemaVersion":1,"name":"Extra Test",
                 "extra":{"authorNote":"备注","customScore":3},
                 "typoField":"should be unknown"}
                """, ScenarioManifest.class);
        assertEquals(Map.of("authorNote", "备注", "customScore", 3), manifest.getExtra());
        assertTrue(manifest.hasExtra());
        assertEquals(List.of("typoField"), manifest.getUnknownFields().keySet().stream().toList());

        Map<String, Object> serialized = om.convertValue(manifest, new TypeReference<>() {});
        @SuppressWarnings("unchecked")
        Map<String, Object> extra = (Map<String, Object>) serialized.get("extra");
        assertEquals("备注", extra.get("authorNote"));
        assertFalse(serialized.containsKey("typoField"), "位置外未知字段不得被序列化进运行时/输出");
        assertFalse(serialized.containsKey("unknownFields"));
    }

    @Test
    void validatorAllowsExtraButRejectsUnknownFieldsInsideTypedStructures(@TempDir Path dir) throws Exception {
        Path root = dir.resolve("scenario");
        writeMinimalScenario(root);
        ObjectNodeUtils.putJson(root.resolve("scenario.json"),
                "{\"schemaVersion\":1,\"language\":\"zh-CN\",\"name\":\"Extra OK\","
                        + "\"playerId\":\"c_hero\",\"startArc\":\"a_main\",\"party\":[],"
                        + "\"entry\":{\"day\":1,\"hour\":8,\"minute\":0,\"location\":\"r_test\"},"
                        + "\"extra\":{\"authorNote\":\"allowed\"}}");
        ValidationResult valid = ScenarioValidator.validateDetailed(fs, root, om);
        assertTrue(valid.getErrors().stream().noneMatch(i -> "unknown_field".equals(i.code())),
                () -> "extra 扩展位应合法: " + valid.getErrors());

        ObjectNodeUtils.putJson(root.resolve("world/world.json"), """
                {"facts":[],"docs":{"world":"world/overview.md"},
                 "anchors":[{"id":"an_1","day":1,"hour":8,"minute":0,"event":"钟声",
                   "effects":{"flags":{"ok":true},"typoEffect":1}}],
                 "reactions":[{"id":"rx_1","when":{"eventContainsAnny":["钟声"]},
                   "effects":{"flags":{"ok":true}}}]}
                """);
        ObjectNodeUtils.putJson(root.resolve("arcs/a_main/arc.json"), """
                {"id":"a_main","kind":"MAIN","title":"Main","status":"ACTIVE",
                 "nodes":[{"id":"n1","ord":1,"scene":"Start","goal":"g","options":[
                   {"kind":"talk","text":"Talk"},{"kind":"investigate","text":"Look"},
                   {"kind":"push","text":"Push"},{"kind":"risk","text":"Risk"}],
                   "advanceAnyFlags":["main_progress"],"advanceOnLocation":[],"advanceAnyKeywords":[]}],
                 "endings":[{"id":"e1","text":"End","rules":[{"flag":"main_progress","typoRule":1}]}],
                 "clues":[],"threats":[]}
                """);
        ValidationResult bad = ScenarioValidator.validateDetailed(fs, root, om);
        assertFalse(bad.isValid());
        assertTrue(bad.getErrors().stream().anyMatch(i -> "unknown_field".equals(i.code())
                && "world.anchors[0].effects".equals(i.path()) && "typoEffect".equals(i.field())), () -> bad.getErrors().toString());
        assertTrue(bad.getErrors().stream().anyMatch(i -> "unknown_field".equals(i.code())
                && "world.reactions[0].when".equals(i.path()) && "eventContainsAnny".equals(i.field())), () -> bad.getErrors().toString());
        assertTrue(bad.getErrors().stream().anyMatch(i -> "unknown_field".equals(i.code())
                && i.field().equals("typoRule") && i.path().contains(".endings[0].rules[0]")), () -> bad.getErrors().toString());

        ObjectNodeUtils.putJson(root.resolve("scenario.json"),
                "{\"schemaVersion\":1,\"language\":\"zh-CN\",\"name\":\"Typo\","
                        + "\"playerId\":\"c_hero\",\"startArc\":\"a_main\",\"party\":[],"
                        + "\"entry\":{\"day\":1,\"hour\":8,\"minute\":0,\"location\":\"r_test\"},"
                        + "\"promptExtras\":{\"narration\":\"prompts/x.txt\"}}");
        ValidationResult badExtras = ScenarioValidator.validateDetailed(fs, root, om);
        assertTrue(badExtras.getErrors().stream().anyMatch(i -> "unknown_field".equals(i.code())
                && "scenario.json.promptExtras".equals(i.path()) && "narration".equals(i.field())), () -> badExtras.getErrors().toString());
    }

    private void writeMinimalScenario(Path root) throws Exception {
        Files.createDirectories(root.resolve("world/regions"));
        Files.createDirectories(root.resolve("characters/c_hero"));
        Files.createDirectories(root.resolve("arcs/a_main"));
        ObjectNodeUtils.putJson(root.resolve("scenario.json"), """
                {"schemaVersion":1,"language":"zh-CN","scenarioId":"s_test","name":"Test Scenario",
                 "description":"d","playerId":"c_hero","startArc":"a_main","party":[],
                 "entry":{"day":1,"hour":8,"minute":0,"location":"r_test"}}
                """);
        ObjectNodeUtils.putJson(root.resolve("world/world.json"),
                "{\"facts\":[],\"docs\":{\"world\":\"world/overview.md\"}}");
        ObjectNodeUtils.putJson(root.resolve("world/regions/r_test.json"),
                "{\"id\":\"r_test\",\"name\":\"Test Region\"}");
        Files.writeString(root.resolve("world/overview.md"), "# Overview\n");
        ObjectNodeUtils.putJson(root.resolve("characters/c_hero/public.json"), """
                {"id":"c_hero","name":"Hero","publicName":"Hero","kind":"INDIVIDUAL","control":"PLAYER","templates":[],"data":{"role":"reporter","known":true}}
                """);
        ObjectNodeUtils.putJson(root.resolve("characters/c_hero/secret.json"), """
                {"id":"c_hero","trueName":"Hero","trueIdentity":"reporter","data":{"persona":"p","secrets":[],"items":[],"stats":{},"abilities":[],"constraints":[]},"beliefs":[]}
                """);
        Files.writeString(root.resolve("characters/c_hero/relations.jsonl"), "");
        ObjectNodeUtils.putJson(root.resolve("arcs/a_main/arc.json"), """
                {"id":"a_main","kind":"MAIN","title":"Main","status":"ACTIVE",
                 "nodes":[{"id":"n1","ord":1,"scene":"Start","goal":"g","options":[
                   {"kind":"talk","text":"Talk"},{"kind":"investigate","text":"Look"},
                   {"kind":"push","text":"Push"},{"kind":"risk","text":"Risk"}],
                   "advanceAnyFlags":["main_progress"],"advanceOnLocation":[],"advanceAnyKeywords":[]}],
                 "endings":[],"clues":[],"threats":[]}
                """);
    }

    private static final class ObjectNodeUtils {
        static void putJson(Path file, String json) throws Exception {
            Files.writeString(file, new ObjectMapper().writerWithDefaultPrettyPrinter()
                    .writeValueAsString(new ObjectMapper().readTree(json)) + "\n");
        }
    }

    @Test
    void newValidationCodesAreEmittedForEmptyRulesAndMembershipRefs(@TempDir Path dir) throws Exception {
        Path root = dir.resolve("scenario");
        writeMinimalScenario(root);
        ObjectNodeUtils.putJson(root.resolve("world/world.json"), """
                {"facts":[],"docs":{"world":"world/overview.md"},
                 "memberships":[{"actorId":"","orgId":""}],
                 "orgKnowledge":[{"orgId":"","factId":""}]}
                """);
        ObjectNodeUtils.putJson(root.resolve("arcs/a_main/arc.json"), """
                {"id":"a_main","kind":"MAIN","title":"Main","status":"ACTIVE",
                 "nodes":[{"id":"n1","ord":1,"scene":"Start","goal":"g","options":[
                   {"kind":"talk","text":"Talk"},{"kind":"investigate","text":"Look"},
                   {"kind":"push","text":"Push"},{"kind":"risk","text":"Risk"}],
                   "advanceAnyFlags":["main_progress"],"advanceOnLocation":[],"advanceAnyKeywords":[]}],
                 "endings":[{"id":"e1","text":"End"}],"clues":[],"threats":[]}
                """);
        ValidationResult result = ScenarioValidator.validateDetailed(fs, root, om);
        assertTrue(result.getErrors().stream().anyMatch(i -> "unknown_member".equals(i.code())), result.getErrors().toString());
        assertTrue(result.getErrors().stream().anyMatch(i -> "unknown_membership_faction".equals(i.code())), result.getErrors().toString());
        assertTrue(result.getErrors().stream().anyMatch(i -> "unknown_org_reference".equals(i.code())), result.getErrors().toString());
        assertTrue(result.getErrors().stream().anyMatch(i -> "unknown_fact_reference".equals(i.code())), result.getErrors().toString());
        assertTrue(result.getErrors().stream().anyMatch(i -> "ending_rules_missing".equals(i.code())
                && "arcs/a_main/arc.json".equals(i.path()) && "endings[0].rules".equals(i.field())), result.getErrors().toString());
    }
}
