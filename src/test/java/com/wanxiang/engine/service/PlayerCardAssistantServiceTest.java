package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.ai.LlmResult;
import com.wanxiang.engine.ai.LlmService;
import com.wanxiang.engine.service.player.PlayerCardAssistantService;
import com.wanxiang.engine.service.prompt.PromptComposer;
import com.wanxiang.engine.service.scenario.ScenarioPromptService;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PlayerCardAssistantServiceTest {

    private final ObjectMapper om = new ObjectMapper();
    private Path scenarioDir;
    private FakeLlm llm;
    private PlayerCardAssistantService service;

    private static final class FakeLlm implements LlmService {
        final List<String> systemPrompts = new ArrayList<>();
        final List<String> userPrompts = new ArrayList<>();
        String next = "{}";

        @Override
        public String chat(String systemPrompt, String userPrompt) {
            return chatDetailed(systemPrompt, userPrompt).content();
        }

        @Override
        public LlmResult chatDetailed(String systemPrompt, String userPrompt) {
            systemPrompts.add(systemPrompt == null ? "" : systemPrompt);
            userPrompts.add(userPrompt == null ? "" : userPrompt);
            return new LlmResult(next, 123, 45);
        }
    }

    @BeforeEach
    void setUp(@TempDir Path dir) throws Exception {
        scenarioDir = dir.resolve("scenario");
        Files.createDirectories(scenarioDir.resolve("world/items"));
        Files.createDirectories(scenarioDir.resolve("world/regions"));
        Files.createDirectories(scenarioDir.resolve("world/factions"));
        Files.createDirectories(scenarioDir.resolve("characters/c_hero"));
        Files.createDirectories(scenarioDir.resolve("arcs/a_main"));
        Files.writeString(scenarioDir.resolve("scenario.json"), """
                {"schemaVersion":1,"language":"zh-CN","name":"Public Test Scenario","description":"A public pitch",
                 "playerId":"c_hero","startArc":"a_main","entry":{"day":1,"hour":8,"minute":0,"location":"r_start"}}
                """, StandardCharsets.UTF_8);
        Files.writeString(scenarioDir.resolve("world/world.json"), """
                {"facts":[{"id":"fct_secret","text":"FACT_SECRET_MARKER"}],
                 "anchors":[{"id":"an_1","day":1,"hour":16,"minute":0,"event":"ANCHOR_SECRET_MARKER","missEffect":"x"}],
                 "docs":{"world":"world/overview.md","items":{"future_watch":"world/items/future_watch.md"}}}
                """, StandardCharsets.UTF_8);
        Files.writeString(scenarioDir.resolve("world/regions/r_start.json"), """
                {"id":"r_start","name":"Start Town","currency":"银元","commonKnowledge":["Locals trade at dawn"]}
                """, StandardCharsets.UTF_8);
        Files.writeString(scenarioDir.resolve("world/factions/f_guild.json"), """
                {"id":"f_guild","name":"Dock Guild","commonKnowledge":["Guild runs the harbor"]}
                """, StandardCharsets.UTF_8);
        Files.writeString(scenarioDir.resolve("world/overview.md"), "Public overview of Start Town.\n", StandardCharsets.UTF_8);
        Files.writeString(scenarioDir.resolve("world/items/future_watch.md"), "ITEM_DOC_SECRET_MARKER\n", StandardCharsets.UTF_8);
        Files.writeString(scenarioDir.resolve("characters/c_hero/public.json"), """
                {"id":"c_hero","name":"Hero","publicName":"The Reporter","kind":"INDIVIDUAL","control":"PLAYER",
                 "templates":[],"data":{"role":"reporter","known":true,"gender":"male","age":"30"}}
                """, StandardCharsets.UTF_8);
        Files.writeString(scenarioDir.resolve("characters/c_hero/secret.json"), """
                {"id":"c_hero","trueName":"SECRET_TRUE_NAME","trueIdentity":"SECRET_IDENTITY",
                 "data":{"persona":"SECRET_PERSONA_MARKER","secrets":[{"id":"s1","text":"TOP_SECRET_PLOT","keywords":["SECRET_KW"],"knownBy":["c_hero"]}]},
                 "beliefs":[]}
                """, StandardCharsets.UTF_8);
        Files.writeString(scenarioDir.resolve("arcs/a_main/truth.md"), "HIDDEN_TRUTH_MARKER\n", StandardCharsets.UTF_8);

        ScenarioRuntimePaths paths = new ScenarioRuntimePaths(
                dir.resolve("scenarios").toString(), "", dir.resolve("runtime").toString(), "", "", "");
        paths.setActive("test", scenarioDir);
        ScenarioPromptService promptService = new ScenarioPromptService(om, scenarioDir.toString());
        llm = new FakeLlm();
        service = new PlayerCardAssistantService(om, llm, paths, promptService, new com.wanxiang.engine.service.store.LocalFileStore());
    }

    @Test
    void generatesNormalizedDraftUsingOnlyPublicContext() {
        llm.next = """
                ```json
                {"name":"Rift Walker","publicName":"Night","trueName":"Lin","trueIdentity":"Outsider","role":"Drifter",
                 "regionId":"r_unknown","aliases":["Night"],
                 "abilities":["space sense","blink"],
                 "items":[{"name":"future watch","count":1,"worldItem":"future_watch"},
                          {"name":"fake item","count":3,"worldItem":"unknown_key"}],
                 "currentGoal":"Find a way home","currentWeight":60,
                 "stats":{"hp":85,"stability":90},
                 "secrets":[{"text":"Came through a rift","keywords":["rift","outsider"],"knownBy":["c_hero","c_missing"]}],
                 "beliefs":[{"text":"This world is unstable","layer":"CORE_WORLDVIEW","certainty":1.5,"truthValue":"MAYBE","source":"instinct"}],
                 "relations":[{"subject":"c_hero","knownAs":"The Reporter","attitude":"wary","text":"Saw him watching","how":"brief encounter"},
                              {"subject":"c_missing","knownAs":"Ghost","attitude":"neutral","text":"","how":""}],
                 "coverName":"Lin","coverJob":"Photographer"}
                ```
                """;
        Map<String, Object> res = service.assist(Map.of(
                "instruction", "A rift traveler looking for home",
                "mode", "generate",
                "card", Map.of("name", "Old Name")));
        assertEquals("generate", res.get("mode"));
        @SuppressWarnings("unchecked")
        Map<String, Object> card = (Map<String, Object>) res.get("card");
        assertEquals("Rift Walker", card.get("name"));
        assertEquals("", card.get("regionId"), "unknown region must be cleared");
        List<?> items = (List<?>) card.get("itemsDetailed");
        assertEquals(2, items.size());
        assertEquals("future_watch", ((Map<?, ?>) items.get(0)).get("worldItem"));
        assertEquals("", ((Map<?, ?>) items.get(1)).get("worldItem"), "unknown worldItem must be cleared");
        List<?> secrets = (List<?>) card.get("secrets");
        assertEquals(List.of("c_hero"), ((Map<?, ?>) secrets.get(0)).get("knownBy"), "unknown knownBy must be dropped");
        List<?> beliefs = (List<?>) card.get("beliefs");
        assertEquals(1.0, ((Number) ((Map<?, ?>) beliefs.get(0)).get("certainty")).doubleValue());
        assertEquals("UNKNOWN", ((Map<?, ?>) beliefs.get(0)).get("truthValue"));
        List<?> relations = (List<?>) card.get("relations");
        assertEquals(1, relations.size(), "unknown relation subject must be dropped");
        assertEquals("c_hero", ((Map<?, ?>) relations.get(0)).get("subject"));

        String system = llm.systemPrompts.get(0);
        String user = llm.userPrompts.get(0);
        assertTrue(system.contains("WANXIANG_CARD_ASSISTANT"));
        assertFalse(system.contains("玩家"));
        assertFalse(system.contains("主角"));
        assertTrue(user.contains("Public Test Scenario"));
        assertTrue(user.contains("Start Town"));
        assertTrue(user.contains("银元"));
        assertTrue(user.contains("c_hero"));
        assertTrue(user.contains("Public overview of Start Town"));
        assertTrue(user.contains("REQUEST_MODE: generate"));
        assertFalse(user.contains("TOP_SECRET_PLOT"));
        assertFalse(user.contains("SECRET_PERSONA_MARKER"));
        assertFalse(user.contains("SECRET_TRUE_NAME"));
        assertFalse(user.contains("FACT_SECRET_MARKER"));
        assertFalse(user.contains("ANCHOR_SECRET_MARKER"));
        assertFalse(user.contains("HIDDEN_TRUTH_MARKER"));
        assertFalse(user.contains("ITEM_DOC_SECRET_MARKER"));
    }

    @Test
    void rejectsBlankInstructionAndInvalidModelJson() {
        assertThrows(IllegalArgumentException.class, () -> service.assist(Map.of("instruction", "  ")));
        llm.next = "not json at all";
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> service.assist(Map.of("instruction", "hero", "mode", "fillEmpty")));
        assertTrue(ex.getMessage().contains("invalid JSON"));
        assertTrue(llm.userPrompts.get(0).contains("REQUEST_MODE: fillEmpty"));
    }

    @Test
    void assistantPromptHasBilingualLocalesWithoutMetaWords() {
        String zh = PromptComposer.composePrompt("player_card_assistant", "zh-CN");
        String en = PromptComposer.composePrompt("player_card_assistant", "en");
        for (String p : List.of(zh, en)) {
            assertTrue(p.contains("WANXIANG_CARD_ASSISTANT"));
            assertTrue(p.contains("items") && p.contains("secrets") && p.contains("beliefs") && p.contains("relations"));
            assertFalse(p.contains("{{include:"));
        }
        assertFalse(zh.contains("玩家"));
        assertFalse(zh.contains("主角"));
    }
}
