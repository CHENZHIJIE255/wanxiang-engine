package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.actor.Belief;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.store.BeliefStore;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.store.ScenarioContentStore;
import com.wanxiang.engine.service.context.ContextBuilder;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.player.PlayerCardOverrideService;
import com.wanxiang.engine.service.player.PlayerCardService;
import com.wanxiang.engine.service.scenario.ScenarioLoader;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import com.wanxiang.engine.service.turn.TurnPipeline;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:wanxiang_card_test;DB_CLOSE_DELAY=-1;NON_KEYWORDS=DAY,HOUR,MINUTE",
        "spring.jpa.hibernate.ddl-auto=validate",
        "wanxiang.llm.mock=true"
})
class PlayerCardServiceTest {

    private static Path runtimeTemp;

    @DynamicPropertySource
    static void runtimeDirs(DynamicPropertyRegistry registry) throws Exception {
        runtimeTemp = Files.createTempDirectory("wanxiang-runtime-card-");
        registry.add("wanxiang.runtime-dir", () -> runtimeTemp.resolve("runtime").toString());
    }

    private static Path scenarioTemp;

    @DynamicPropertySource
    static void scenarioLibrary(DynamicPropertyRegistry registry) throws Exception {
        Path libraryRoot = Files.createTempDirectory("wanxiang-scenario-card-");
        scenarioTemp = libraryRoot.resolve("timecop_1924");
        copyTree(Paths.get("scenarios/timecop_1924"), scenarioTemp);
        registry.add("wanxiang.scenarios-dir", libraryRoot::toString);
    }

    private static void copyTree(Path src, Path dst) throws Exception {
        try (Stream<Path> walk = Files.walk(src)) {
            for (Path p : walk.toList()) {
                Path target = dst.resolve(src.relativize(p));
                if (Files.isDirectory(p)) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    Files.copy(p, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    @Autowired PlayerCardService service;
    @Autowired ActorStore actorRepo;
    @Autowired ScenarioContentStore contentStore;
    @Autowired BeliefStore beliefRepo;
    @Autowired SaveStateStore saveRepo;
    @Autowired TurnPipeline pipeline;
    @Autowired ContextBuilder contextBuilder;
    @Autowired KnowledgeService knowledgeService;
    @Autowired ScenarioRuntimePaths runtimePaths;
    @Autowired ScenarioLoader scenarioLoader;
    @Autowired PlayerCardOverrideService overrideService;
    @Autowired ObjectMapper om;

    @BeforeEach
    void resetState() {
        pipeline.reset();
    }

    private Map<String, Object> customRequest(String name) {
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("name", name);
        req.put("role", "Custom investigator");
        req.put("gender", "female");
        req.put("age", "29");
        req.put("appearance", "grey coat");
        req.put("persona", "# " + name + "\n\nA custom backstory.");
        req.put("abilities", List.of("deduction", "lockpicking"));
        req.put("items", List.of("notebook", "revolver"));
        req.put("currentGoal", "Find the truth");
        req.put("constraints", List.of("never harm innocents"));
        req.put("coverName", "Anna Weber");
        req.put("coverJob", "reporter");
        req.put("coverLanguage", "German");
        req.put("coverDocuments", List.of("press card"));
        return req;
    }

    @Test
    void customizeProtagonistCardAtStart() throws Exception {
        SaveState st0 = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        String playerId = st0.getPlayerId();
        Map<String, Object> before = service.getCard();
        assertEquals("preset", before.get("mode"));
        assertFalse(String.valueOf(before.get("name")).isBlank());

        Map<String, Object> view = service.saveCard(customRequest("Test Protagonist"));
        assertEquals("Test Protagonist", view.get("name"));
        assertEquals("Custom investigator", view.get("role"));
        assertEquals("female", view.get("gender"));
        assertEquals(List.of("notebook", "revolver"), view.get("items"));

        Actor player = actorRepo.findById(playerId).orElseThrow();
        assertEquals("Test Protagonist", player.getName());
        assertEquals("Custom investigator", player.getData().get("role"));
        assertEquals(List.of("deduction", "lockpicking"), player.getData().get("abilities"));
        assertEquals("Find the truth", service.getCard().get("currentGoal"));
        assertTrue(contentStore.findTextBlockByOwnerIdAndField(playerId, "persona").orElseThrow().getContent()
                .contains("Test Protagonist"));

        Path charDir;
        try (Stream<Path> walk = Files.walk(scenarioTemp.resolve("characters"))) {
            charDir = walk.filter(p -> p.getFileName().toString().equals("public.json"))
                    .filter(p -> {
                        try { return playerId.equals(om.readTree(p.toFile()).path("id").asText()); }
                        catch (Exception e) { return false; }
                    }).map(Path::getParent).findFirst().orElseThrow();
        }
        // 静态角色卡保持原样，自定义主角只写入运行时 overrides
        JsonNode staticPub = om.readTree(charDir.resolve("public.json").toFile());
        assertNotEquals("Test Protagonist", staticPub.path("name").asText(), "静态主角卡不应被自定义主角改写");
        assertFalse(Files.exists(charDir.resolve("impressions.json")), "派生的 impressions 不再写回静态角色目录");

        Path overrideDir = runtimePaths.overridesDir().resolve("characters").resolve(playerId);
        JsonNode pub = om.readTree(overrideDir.resolve("public.json").toFile());
        JsonNode sec = om.readTree(overrideDir.resolve("secret.json").toFile());
        assertEquals("Test Protagonist", pub.path("name").asText());
        assertEquals("Anna Weber", pub.path("publicName").asText());
        assertEquals("Anna Weber", pub.path("data").path("cover").path("name").asText());
        assertEquals("Test Protagonist", sec.path("trueName").asText());
        assertEquals("Custom investigator", sec.path("trueIdentity").asText());
        assertTrue(sec.path("data").path("persona").asText().contains("A custom backstory"));
        assertTrue(sec.path("data").path("secrets").isArray());
        assertFalse(Files.exists(overrideDir.resolve("card.json")));
        // 结构化角色数据（publicInfo/secretInfo/relations/impressions）在自定义主角后必须保留
        Actor playerAfterSave = actorRepo.findById(playerId).orElseThrow();
        assertTrue(playerAfterSave.getData().get("publicInfo") instanceof Map<?, ?>);
        assertTrue(playerAfterSave.getData().get("secretInfo") instanceof Map<?, ?>);
        assertEquals("Anna Weber", playerAfterSave.getData().get("publicName"));
        assertTrue(playerAfterSave.getData().get("relations") instanceof List<?>);
        assertTrue(playerAfterSave.getData().get("impressions") instanceof Map<?, ?>);
        // 其他角色对主角的初始认知同步改名：知情人看到新真名，不知情者看到新公开化名
        int checkedKnown = 0, checkedUnknown = 0;
        for (Actor other : actorRepo.findAll()) {
            if (other.getId().equals(playerId) || other.getControl() != com.wanxiang.engine.domain.shared.Control.AI) continue;
            Map<String, Object> imp = knowledgeService.impressionFor(other.getId(), playerId);
            if (imp == null) continue;
            if (Boolean.TRUE.equals(imp.get("knowsIdentity"))) {
                assertEquals("Test Protagonist", imp.get("knownAs"), "知情角色应改用新真名：" + other.getName());
                checkedKnown++;
            } else {
                assertEquals("Anna Weber，reporter", imp.get("knownAs"), "不知情角色应改用新公开化名：" + other.getName());
                checkedUnknown++;
            }
        }
        assertTrue(checkedKnown > 0 && checkedUnknown > 0, "场景中应同时存在知情与不知情角色以验证改名传播");

        SaveState st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertEquals(2, ((List<?>) st.getData().get("inventory")).size());
        String ctx = contextBuilder.build(st, "test input");
        assertTrue(ctx.contains("Test Protagonist的档案】"));
        assertTrue(ctx.contains("Test Protagonist"));
        assertTrue(ctx.contains("Anna Weber"));
        assertTrue(ctx.contains("deduction"));

        // 静态同步仍应保留运行时自定义主角（自定义优先）
        scenarioLoader.syncStaticFrom(scenarioTemp);
        assertEquals(staticPub.path("name").asText(), om.readTree(charDir.resolve("public.json").toFile()).path("name").asText());
        overrideService.applyActiveOverrides();
        assertEquals("Test Protagonist", actorRepo.findById(playerId).orElseThrow().getName());

        pipeline.reset();
        SaveState afterReset = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertEquals("Test Protagonist", actorRepo.findById(playerId).orElseThrow().getName());
        assertEquals(2, ((List<?>) afterReset.getData().get("inventory")).size());

        afterReset.getData().put("turnNo", 1);
        saveRepo.save(afterReset);
        assertThrows(IllegalArgumentException.class, () -> service.saveCard(customRequest("Late Edit")));
    }

    @Test
    void rejectsNameCollisionWithAnotherCharacter() {
        String otherName = actorRepo.findAll().stream()
                .map(Actor::getName)
                .filter(n -> !n.equals(service.getCard().get("name")))
                .findFirst().orElseThrow();
        Map<String, Object> req = customRequest(otherName);
        assertThrows(IllegalArgumentException.class, () -> service.saveCard(req));
    }

    @Test
    void addNewProtagonistKeepsOriginalAndCanRestore() throws Exception {
        SaveState st0 = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        String originalId = st0.getPlayerId();
        Actor original0 = actorRepo.findById(originalId).orElseThrow();
        String originalName = original0.getName();
        List<String> originalParty = new java.util.ArrayList<>();
        if (st0.getData().get("party") instanceof List<?> pl) for (Object o : pl) originalParty.add(String.valueOf(o));

        Map<String, Object> req = customRequest("Added Hero");
        req.put("mode", "new");
        req.put("keepOriginalAs", "party");
        Map<String, Object> view = service.saveCard(req);
        assertEquals("new", view.get("mode"));
        assertEquals("Added Hero", view.get("name"));
        String customId = String.valueOf(view.get("playerId"));
        assertNotEquals(originalId, customId);

        Actor original = actorRepo.findById(originalId).orElseThrow();
        assertEquals(Control.AI, original.getControl());
        assertEquals(originalName, original.getName());
        Actor custom = actorRepo.findById(customId).orElseThrow();
        assertEquals(Control.PLAYER, custom.getControl());
        assertEquals("Added Hero", custom.getName());

        SaveState st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertEquals(customId, st.getPlayerId());
        assertTrue(((List<?>) st.getData().get("party")).contains(originalId));
        assertTrue(Files.isRegularFile(runtimePaths.overridesDir().resolve("characters").resolve(customId).resolve("public.json")));
        assertTrue(contextBuilder.build(st, "test").contains("当前由玩家扮演的主角是 Added Hero"));

        // 静态同步 + 应用覆盖后仍保持新主角与原主角 NPC 状态
        scenarioLoader.syncStaticFrom(scenarioTemp);
        overrideService.applyActiveOverrides();
        st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertEquals(customId, st.getPlayerId());
        assertEquals(Control.PLAYER, actorRepo.findById(customId).orElseThrow().getControl());
        assertEquals(Control.AI, actorRepo.findById(originalId).orElseThrow().getControl());
        assertTrue(((List<?>) st.getData().get("party")).contains(originalId));

        // 可以再次编辑新主角，并切换原主角为普通 NPC
        Map<String, Object> req2 = customRequest("Added Hero 2");
        req2.put("mode", "new");
        req2.put("keepOriginalAs", "npc");
        Map<String, Object> view2 = service.saveCard(req2);
        assertEquals(customId, view2.get("playerId"));
        assertEquals("Added Hero 2", view2.get("name"));
        st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertFalse(((List<?>) st.getData().get("party")).contains(originalId));
        assertEquals(1, actorRepo.findAll().stream().filter(a -> "Added Hero 2".equals(a.getName())).count());

        // 恢复原主角：移除自定义主角并回到原主角 PLAYER
        Map<String, Object> restored = service.saveCard(Map.of("mode", "restore"));
        assertEquals("preset", restored.get("mode"));
        assertEquals(originalId, restored.get("playerId"));
        assertTrue(actorRepo.findById(customId).isEmpty());
        assertEquals(Control.PLAYER, actorRepo.findById(originalId).orElseThrow().getControl());
        st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertEquals(originalId, st.getPlayerId());
        assertEquals(originalParty, st.getData().get("party"));
        assertFalse(Files.exists(runtimePaths.overridesDir().resolve("characters").resolve(customId)));
    }

    @Test
    void customProtagonistCardSupportsFullEditableFieldsAndNoAgenda() throws Exception {
        SaveState st0 = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        String originalId = st0.getPlayerId();
        Actor original = actorRepo.findById(originalId).orElseThrow();
        Map<String, Object> before = service.getCard();
        Map<?, ?> options = (Map<?, ?>) before.get("options");
        assertNotNull(options);
        assertFalse(((List<?>) options.get("actors")).isEmpty());
        assertTrue(((List<?>) options.get("actors")).stream().anyMatch(a -> originalId.equals(((Map<?, ?>) a).get("id"))));
        List<?> regionRows = (List<?>) options.get("regions");
        assertFalse(regionRows.isEmpty());
        String regionId = String.valueOf(((Map<?, ?>) regionRows.get(0)).get("id"));

        Map<String, Object> req = customRequest("Full Hero");
        req.put("mode", "new");
        req.put("keepOriginalAs", "npc");
        req.put("publicName", "Night Watch");
        req.put("trueName", "Full Hero Real");
        req.put("trueIdentity", "Secretive wanderer");
        req.put("regionId", regionId);
        req.put("aliases", List.of("Night Watch", "Wanderer"));
        req.put("examples", "Example: watches first, acts second.");
        req.put("ultimateGoal", "Return home");
        req.put("ultimateWeight", 95);
        req.put("arcGoal", "Learn the city");
        req.put("arcWeight", 75);
        req.put("currentGoal", "Find a safe place");
        req.put("currentWeight", 60);
        req.put("abilities", List.of("telekinesis", "precognition"));
        req.put("constraints", List.of("never kill"));
        req.put("itemsDetailed", List.of(
                Map.of("name", "old watch", "count", 1, "worldItem", ""),
                Map.of("name", "cash", "count", 25, "worldItem", "")));
        req.put("stats", Map.of("hp", 80, "stability", 90));
        req.put("secrets", List.of(Map.of("text", "Came from another universe", "keywords", List.of("another universe", "rift"), "knownBy", List.of(originalId))));
        req.put("beliefs", List.of(Map.of("text", "This world is not my home", "layer", "CORE_WORLDVIEW", "certainty", 0.9,
                "truthValue", "UNKNOWN", "source", "memory", "falsifiable", true)));
        req.put("relations", List.of(Map.of("subject", originalId, "knownAs", original.getName(), "attitude", "wary",
                "knowsIdentity", false, "text", "Saw this person nearby", "how", "Noticed them observing")));

        Map<String, Object> view = service.saveCard(req);
        assertEquals("new", view.get("mode"));
        assertEquals("Night Watch", view.get("publicName"));
        assertEquals("Full Hero Real", view.get("trueName"));
        assertEquals(regionId, view.get("regionId"));
        assertEquals(95, ((Number) view.get("ultimateWeight")).intValue());
        assertEquals(80, ((Number) ((Map<?, ?>) view.get("stats")).get("hp")).intValue());
        List<?> viewSecrets = (List<?>) view.get("secrets");
        assertEquals(1, viewSecrets.size());
        assertEquals(List.of("another universe", "rift"), ((Map<?, ?>) viewSecrets.get(0)).get("keywords"));
        assertTrue(((List<?>) ((Map<?, ?>) viewSecrets.get(0)).get("knownBy")).contains(originalId));
        List<?> viewBeliefs = (List<?>) view.get("beliefs");
        assertEquals(1, viewBeliefs.size());
        assertEquals("This world is not my home", ((Map<?, ?>) viewBeliefs.get(0)).get("text"));
        List<?> viewRelations = (List<?>) view.get("relations");
        assertEquals(1, viewRelations.size());
        assertEquals(originalId, ((Map<?, ?>) viewRelations.get(0)).get("subject"));
        List<?> itemsDetailed = (List<?>) view.get("itemsDetailed");
        assertEquals(2, itemsDetailed.size());
        assertEquals(25, ((Number) ((Map<?, ?>) itemsDetailed.get(1)).get("count")).intValue());

        String customId = String.valueOf(view.get("playerId"));
        Path dir = runtimePaths.overridesDir().resolve("characters").resolve(customId);
        JsonNode pub = om.readTree(dir.resolve("public.json").toFile());
        JsonNode sec = om.readTree(dir.resolve("secret.json").toFile());
        assertEquals("Night Watch", pub.path("publicName").asText());
        assertEquals(regionId, pub.path("data").path("regionId").asText());
        assertEquals("Full Hero Real", sec.path("trueName").asText());
        assertEquals("Example: watches first, acts second.", sec.path("data").path("examples").asText());
        assertFalse(sec.path("data").has("agenda"), "custom character card must not define agenda");
        assertEquals("CORE_WORLDVIEW", sec.path("beliefs").get(0).path("layer").asText());
        String relLine = Files.readString(dir.resolve("relations.jsonl")).lines().findFirst().orElse("");
        assertTrue(relLine.contains(originalId));

        Actor custom = actorRepo.findById(customId).orElseThrow();
        assertFalse(custom.getData().containsKey("agenda"));
        assertEquals("Secretive wanderer", custom.getData().get("trueIdentity"));
        List<Belief> savedBeliefs = beliefRepo.findByHolderId(customId);
        assertEquals(1, savedBeliefs.size());
        assertEquals("This world is not my home", savedBeliefs.get(0).getText());
        assertTrue(contentStore.findTextBlockByOwnerIdAndField(customId, "examples").orElseThrow().getContent().contains("watches first"));
        assertTrue(contentStore.findTextBlockByOwnerIdAndField(customId, "secrets").orElseThrow().getContent().contains("another universe"));
        SaveState st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertEquals(25, ((Number) ((Map<?, ?>) ((List<?>) st.getData().get("inventory")).get(1)).get("count")).intValue());

        // 保存后重新读取完整卡片
        Map<String, Object> reloaded = service.getCard();
        assertEquals("new", reloaded.get("mode"));
        assertEquals("Night Watch", reloaded.get("publicName"));
        assertEquals(1, ((List<?>) reloaded.get("beliefs")).size());

        // 恢复预设角色会移除自定义角色与其信念
        service.saveCard(Map.of("mode", "restore"));
        assertTrue(actorRepo.findById(customId).isEmpty());
        assertTrue(beliefRepo.findByHolderId(customId).isEmpty());
        assertFalse(Files.exists(runtimePaths.overridesDir().resolve("characters").resolve(customId)));
    }

    @Test
    void rejectsUnsupportedPlayerSelectionFormatVersion() throws Exception {
        Path file = overrideService.playerSelectionFile();
        String backup = Files.exists(file) ? Files.readString(file) : null;
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, "{\"mode\":\"preset\"}");
            assertNull(overrideService.readPlayerSelection(), "缺失 formatVersion 的旧选择文件应被忽略");

            overrideService.writePlayerSelection(Map.of("mode", "preset"));
            JsonNode written = om.readTree(Files.readString(file));
            assertEquals(PlayerCardOverrideService.SELECTION_FORMAT_VERSION, written.path("formatVersion").asInt());
            assertNotNull(overrideService.readPlayerSelection());

            Files.writeString(file, "{\"formatVersion\":0,\"mode\":\"preset\"}");
            assertNull(overrideService.readPlayerSelection());
            Files.writeString(file, "{\"formatVersion\":99,\"mode\":\"preset\"}");
            assertNull(overrideService.readPlayerSelection());
        } finally {
            if (backup == null) Files.deleteIfExists(file);
            else Files.writeString(file, backup);
        }
    }

}
