package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.arc.Arc;
import com.wanxiang.engine.domain.arc.ArcNode;
import com.wanxiang.engine.domain.actor.Belief;
import com.wanxiang.engine.domain.content.Membership;
import com.wanxiang.engine.domain.event.Event;
import com.wanxiang.engine.domain.state.GameMode;
import com.wanxiang.engine.domain.state.GameSessionState;
import com.wanxiang.engine.domain.shared.OwnerType;
import com.wanxiang.engine.domain.shared.Scope;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.domain.content.Template;
import com.wanxiang.engine.domain.content.TextBlock;
import com.wanxiang.engine.domain.shared.TruthValue;
import com.wanxiang.engine.domain.content.WorldFact;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.store.AttitudeStore;
import com.wanxiang.engine.service.store.BeliefStore;
import com.wanxiang.engine.service.store.ArcStore;
import com.wanxiang.engine.service.store.EventStore;
import com.wanxiang.engine.service.store.MemoryStore;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.store.ScenarioContentStore;
import com.wanxiang.engine.service.context.ContextBuilder;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import com.wanxiang.engine.service.scenario.ScenarioRuntimeService;
import com.wanxiang.engine.service.turn.TurnListener;
import com.wanxiang.engine.service.turn.TurnPipeline;
import com.wanxiang.engine.support.ScriptedLlm;
import com.wanxiang.engine.support.TestLlmConfig;
import com.wanxiang.engine.web.CodexController;
import com.wanxiang.engine.web.PlayerReadController;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.ActorData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:wanxiang_flow_test;DB_CLOSE_DELAY=-1;NON_KEYWORDS=DAY,HOUR,MINUTE",
        "spring.jpa.hibernate.ddl-auto=validate",
        "wanxiang.llm.mock=true"
})
@Import(TestLlmConfig.class)
class TurnPipelineIntegrationTest {

    private static Path runtimeTemp;

    @DynamicPropertySource
    static void runtimeDirs(DynamicPropertyRegistry registry) throws Exception {
        runtimeTemp = Files.createTempDirectory("wanxiang-runtime-flow-");
        Path runtimeRoot = runtimeTemp.resolve("runtime");
        Files.createDirectories(runtimeRoot);
        Files.writeString(runtimeRoot.resolve(".active"), "timecop_1924\n");
        registry.add("wanxiang.runtime-dir", runtimeRoot::toString);
    }

    @Autowired TurnPipeline pipeline;
    @Autowired ScriptedLlm scriptedLlm;
    @Autowired SaveStateStore saveRepo;
    @Autowired ActorStore actorRepo;
    @Autowired ArcStore arcStore;
    @Autowired BeliefStore beliefRepo;
    @Autowired AttitudeStore attitudeRepo;
    @Autowired ActorReader actorReader;
    @Autowired EventStore eventRepo;
    @Autowired MemoryStore memoryRepo;
    @Autowired CodexController codexController;
    @Autowired PlayerReadController playerReadController;
    @Autowired ScenarioRuntimePaths runtimePaths;
    @Autowired SaveSlotService saveSlotService;
    @Autowired ScenarioRuntimeService runtimeService;
    @Autowired ContextBuilder contextBuilder;
    @Autowired ScenarioContentStore contentStore;
    @Autowired ObjectMapper om;

    private String playerId;
    private String playerName;

    @BeforeEach
    void setUp() {
        scriptedLlm.reset();
        pipeline.reset();
        SaveState st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        playerId = st.getPlayerId();
        playerName = actorReader.find(playerId).map(ActorView::name).orElse(playerId);
    }

    private String factResponse(Map<String, Object> deltas) {
        try {
            Map<String, Object> fact = new LinkedHashMap<>();
            fact.put("actor", playerId);
            fact.put("name", playerName);
            fact.put("did", "acted as instructed");
            fact.put("result", "done");
            fact.put("visible", "full");
            Map<String, Object> root = new LinkedHashMap<>();
            root.put("facts", List.of(fact));
            root.put("deltas", deltas);
            return om.writeValueAsString(root);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private String narrativeResponse(String narration) {
        try {
            return om.writeValueAsString(Map.of("narration", narration, "options", List.of(
                    Map.of("kind", "push", "text", "Push forward"),
                    Map.of("kind", "investigate", "text", "Observe carefully"),
                    Map.of("kind", "talk", "text", "Talk to someone"),
                    Map.of("kind", "risk", "text", "Take a risk"))));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void scriptTurn(String factsResponse, String narration) {
        scriptedLlm.enqueue(factsResponse, narrativeResponse(narration), "{\"time\":\"+10m\"}", "{\"pass\":true}");
    }

    private List<Actor> partyActors(SaveState st) {
        List<?> ids = (List<?>) st.getData().get("party");
        return ids.stream().map(id -> actorRepo.findById(String.valueOf(id)).orElse(null))
                .filter(java.util.Objects::nonNull).toList();
    }

    @Test
    void rollbackRestoresMultiTurnStateEventsMemoriesAndAllowsReplay() throws Exception {
        Map<String, Object> d1 = new LinkedHashMap<>();
        d1.put("time", "+20m");
        d1.put("flags", Map.of("rollback_flag_1", true));
        d1.put("new_facts", List.of("回滚测试设定一号"));
        d1.put("items", List.of(Map.of("name", "回滚测试物品", "count", 1)));
        d1.put("affinity", Map.of("周铎", 2));
        d1.put("newEvents", List.of(Map.of("summary", "第一回合事件", "witnessed_by", List.of(playerId))));
        scriptTurn(factResponse(d1), "第一回合叙事。");
        pipeline.run("第一回合行动");
        assertEquals(1, saveRepo.find(TurnPipeline.SLOT).orElseThrow().getData().get("turnNo"));

        Map<String, Object> d2 = new LinkedHashMap<>();
        d2.put("time", "+20m");
        d2.put("flags", Map.of("rollback_flag_2", true));
        d2.put("newEvents", List.of(Map.of("summary", "第二回合事件", "witnessed_by", List.of(playerId))));
        scriptTurn(factResponse(d2), "第二回合叙事。");
        pipeline.run("第二回合行动");
        assertEquals(2, saveRepo.find(TurnPipeline.SLOT).orElseThrow().getData().get("turnNo"));

        Map<String, Object> res = pipeline.rollback(1);
        assertEquals(true, res.get("rolledBack"));
        assertEquals(1, res.get("turnNo"));
        SaveState st1 = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertEquals(1, SaveStateData.of(st1).turnNo());
        assertTrue(Boolean.TRUE.equals(SaveStateData.of(st1).flags().get("rollback_flag_1")));
        assertFalse(SaveStateData.of(st1).flags().containsKey("rollback_flag_2"));
        assertEquals(List.of("第一回合事件"),
                eventRepo.findAllByOrderByDayDescHourDescMinuteDesc().stream().map(e -> e.getSummary()).toList());
        assertEquals(1, memoryRepo.count());
        assertEquals(1, attitudeRepo.count());
        assertTrue(String.valueOf(st1.getData().get("facts")).contains("回滚测试设定一号"));

        Map<String, Object> res0 = pipeline.rollback(1);
        assertEquals(0, res0.get("turnNo"));
        SaveState st0 = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertEquals(0, SaveStateData.of(st0).turnNo());
        assertTrue(SaveStateData.of(st0).flags().isEmpty());
        assertEquals(0, eventRepo.count());
        assertEquals(0, memoryRepo.count());
        assertEquals(0, attitudeRepo.count());
        assertTrue(pipeline.snapshotInfo().get("availableSteps").equals(0));
        assertThrows(IllegalArgumentException.class, () -> pipeline.rollback(1));

        // 回滚后仍可继续新回合（线性历史）
        scriptTurn(factResponse(Map.of("time", "+10m", "flags", Map.of("replay_flag", true))), "回滚后重玩。");
        pipeline.run("回滚后行动");
        SaveState replayed = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertEquals(1, SaveStateData.of(replayed).turnNo());
        assertTrue(Boolean.TRUE.equals(SaveStateData.of(replayed).flags().get("replay_flag")));
    }

    @Test
    void v3RollbackRestoresStaticProjectionAndContinuesPlay() throws Exception {
        scriptTurn(factResponse(Map.of("time", "+10m")), "Rollback source narration.");
        pipeline.run("before rollback");
        Map<String, Object> rolled = pipeline.rollback(1);
        assertEquals(0, ((Number) rolled.get("turnNo")).intValue());

        SaveState st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        Actor player = actorRepo.findById(st.getPlayerId()).orElseThrow();
        assertTrue(player.getData().containsKey("publicInfo"), "v3 快照恢复后必须同步回角色静态信息");
        Arc arc = arcStore.findArcById(SaveStateData.of(st).activeArc()).orElseThrow();
        assertFalse(arc.getTitle().isBlank(), "v3 快照恢复后必须同步回支线静态标题");
        assertNotNull(arc.getData().get("endings"), "v3 快照恢复后必须同步回支线结局配置");
        assertFalse(arcStore.findNodesByArcIdOrderByOrdAsc(arc.getId()).isEmpty(), "静态支线节点应按当前剧本重建");

        scriptTurn(factResponse(Map.of("time", "+10m")), "Narration after v3 restore.");
        Map<String, Object> next = pipeline.run("continue after rollback");
        assertEquals(1, ((Number) next.get("turnNo")).intValue());
        assertEquals("Narration after v3 restore.", next.get("narration"));
    }

    @Test
    void openingActiveScenarioDoesNotWaitForRunningTurnLock() throws Exception {
        String activeId = runtimePaths.activeScenarioId();
        CountDownLatch held = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService ex = Executors.newFixedThreadPool(2);
        Future<?> holder = ex.submit(() -> {
            pipeline.withTurnLock(() -> {
                held.countDown();
                release.await(5, TimeUnit.SECONDS);
                return null;
            });
            return null;
        });
        try {
            assertTrue(held.await(2, TimeUnit.SECONDS));
            Future<Map<String, Object>> openFuture = ex.submit(() -> runtimeService.openScenario(activeId));
            Map<String, Object> opened = openFuture.get(2, TimeUnit.SECONDS);
            assertEquals(true, opened.get("noop"));
        } finally {
            release.countDown();
            holder.get(5, TimeUnit.SECONDS);
            ex.shutdownNow();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void saveSlotsCanBeCreatedLoadedAndDeleted() throws Exception {
        Map<String, Object> d1 = new LinkedHashMap<>();
        d1.put("time", "+10m");
        d1.put("new_facts", List.of("存档槽分支一"));
        scriptTurn(factResponse(d1), "存档槽第一回合。");
        pipeline.run("第一回合行动");
        Map<String, Object> slot = saveSlotService.create(Map.of("name", "Branch A"));
        String slotId = String.valueOf(slot.get("id"));
        String importedId = null;
        try {
            assertEquals(1, ((Number) slot.get("turnNo")).intValue());
            assertEquals("Branch A", slot.get("name"));
            Map<String, Object> renamed = saveSlotService.rename(slotId, Map.of("name", "Branch Renamed"));
            assertEquals("Branch Renamed", renamed.get("name"));
            Map<String, Object> listed = saveSlotService.list();
            List<Map<String, Object>> slots = (List<Map<String, Object>>) listed.get("slots");
            assertTrue(slots.stream().anyMatch(s -> slotId.equals(s.get("id")) && "Branch Renamed".equals(s.get("name"))));

            // 导出/导入存档槽 zip
            byte[] zip = saveSlotService.exportZip(slotId);
            assertTrue(zip.length > 100);
            Map<String, Object> imported = saveSlotService.importZip(zip, "branch.zip");
            importedId = String.valueOf(imported.get("id"));
            assertEquals("Branch Renamed", imported.get("name"));
            assertEquals(1, ((Number) imported.get("turnNo")).intValue());
            assertThrows(IllegalArgumentException.class, () -> saveSlotService.importZip(new byte[]{1, 2, 3}, "bad.zip"));

            Map<String, Object> d2 = new LinkedHashMap<>();
            d2.put("time", "+10m");
            d2.put("new_facts", List.of("存档槽分支二"));
            scriptTurn(factResponse(d2), "存档槽第二回合。");
            pipeline.run("第二回合行动");
            assertEquals(2, SaveStateData.of(saveRepo.find(TurnPipeline.SLOT).orElseThrow()).turnNo());

            // 覆盖导入出来的存档槽为当前第 2 回合
            Map<String, Object> overwritten = saveSlotService.overwrite(importedId);
            assertEquals(2, ((Number) overwritten.get("turnNo")).intValue());
            assertEquals("Branch Renamed", overwritten.get("name"));

            // 读取原存档槽恢复第 1 回合
            Map<String, Object> loaded = saveSlotService.load(slotId);
            assertEquals(true, loaded.get("loaded"));
            assertEquals(1, ((Number) loaded.get("turnNo")).intValue());
            SaveState restored = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
            assertEquals(1, SaveStateData.of(restored).turnNo());
            assertTrue(SaveStateData.of(restored).facts().contains("存档槽分支一"));
            assertFalse(SaveStateData.of(restored).facts().contains("存档槽分支二"));
            assertEquals(0, ((Number) pipeline.snapshotInfo().get("availableSteps")).intValue());
            assertThrows(IllegalArgumentException.class, () -> saveSlotService.rename(slotId, Map.of("name", "")));

            assertThrows(IllegalArgumentException.class, () -> saveSlotService.load("s_missing"));
            assertThrows(IllegalArgumentException.class, () -> saveSlotService.load("../escape"));
        } finally {
            try { saveSlotService.delete(slotId); } catch (Exception ignored) { }
            if (importedId != null) {
                try { saveSlotService.delete(importedId); } catch (Exception ignored) { }
            }
        }
        List<Map<String, Object>> remaining = (List<Map<String, Object>>) saveSlotService.list().get("slots");
        String importedSlotId = importedId;
        assertFalse(remaining.stream().anyMatch(m -> slotId.equals(m.get("id")) || String.valueOf(m.get("id")).equals(importedSlotId)));
    }

    @Test
    @SuppressWarnings("unchecked")
    void movingToChildRegionRecordsAncestorsAndExposesPublicRegionCodex() throws Exception {
        Actor province = Actor.builder().id("r_cx_prov").name("Codex Province").kind(ActorKind.REGION)
                .data(new LinkedHashMap<>(Map.of("commonKnowledge", List.of("Province public fact")))).build();
        Actor city = Actor.builder().id("r_cx_city").name("Codex City").kind(ActorKind.REGION)
                .data(new LinkedHashMap<>(Map.of("parentId", "r_cx_prov", "currency", "Codex Mark",
                        "commonKnowledge", List.of("City public fact")))).build();
        Actor unseen = Actor.builder().id("r_cx_unseen").name("Unseen Place").kind(ActorKind.REGION)
                .data(new LinkedHashMap<>(Map.of("commonKnowledge", List.of("Hidden fact")))).build();
        Actor faction = Actor.builder().id("f_cx_guild").name("Codex Guild").kind(ActorKind.FACTION)
                .data(new LinkedHashMap<>(Map.of("commonKnowledge", List.of("Guild public fact")))).build();
        actorRepo.saveAll(List.of(province, city, unseen, faction));
        Membership membership = Membership.builder().id("m_cx_1").actorId(playerId).orgId("f_cx_guild")
                .role("Member").clearance(3).sinceDay(1).build();
        contentStore.saveMembership(membership);
        TextBlock itemDoc = TextBlock.builder().id("tb_cx_item").ownerType(OwnerType.WORLD).ownerId("i_cx_token")
                .field("lore").gmOnly(false).content("# Codex Token\n\nA token issued by the Codex Guild.").build();
        contentStore.saveTextBlock(itemDoc);
        try {
            Map<String, Object> deltas = new LinkedHashMap<>();
            deltas.put("time", "+10m");
            deltas.put("location", "Codex City");
            deltas.put("items", List.of(new LinkedHashMap<>(Map.of("name", "Codex Token", "count", 2, "worldItem", "cx_token"))));
            scriptTurn(factResponse(deltas), "You arrive in Codex City.");
            pipeline.run("travel to Codex City");
            SaveState st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
            assertEquals("r_cx_city", st.getLocationId());
            List<String> visited = SaveStateData.of(st).visitedRegions();
            assertTrue(visited.contains("r_cx_city"));
            assertTrue(visited.contains("r_cx_prov"));

            Map<String, Object> codex = codexController.codex();
            List<Map<String, Object>> regions = (List<Map<String, Object>>) codex.get("regions");
            Map<String, Object> cityRec = regions.stream()
                    .filter(r -> "r_cx_city".equals(r.get("id"))).findFirst().orElseThrow();
            assertEquals(List.of("Codex Province", "Codex City"), cityRec.get("path"));
            assertEquals("Codex Mark", cityRec.get("currency"));
            assertEquals(List.of("City public fact"), cityRec.get("commonKnowledge"));
            assertEquals(true, cityRec.get("current"));
            String ctx = contextBuilder.build(st, "look around");
            assertTrue(ctx.contains("当地通用货币：Codex Mark"));
            assertTrue(regions.stream().anyMatch(r -> "r_cx_prov".equals(r.get("id"))));
            assertFalse(regions.stream().anyMatch(r -> "r_cx_unseen".equals(r.get("id"))));
            assertFalse(codex.toString().contains("Hidden fact"));

            List<Map<String, Object>> factions = (List<Map<String, Object>>) codex.get("factions");
            Map<String, Object> guild = factions.stream().filter(f -> "f_cx_guild".equals(f.get("id"))).findFirst().orElseThrow();
            assertEquals("Member", guild.get("playerRole"));
            assertEquals(List.of("Guild public fact"), guild.get("commonKnowledge"));
            List<Map<String, Object>> items = (List<Map<String, Object>>) codex.get("items");
            Map<String, Object> token = items.stream().filter(i -> "Codex Token".equals(i.get("name"))).findFirst().orElseThrow();
            assertEquals(2, ((Number) token.get("count")).intValue());
            assertTrue(String.valueOf(token.get("description")).contains("A token issued by the Codex Guild."));
            List<Map<String, Object>> people = (List<Map<String, Object>>) codex.get("people");
            assertTrue(people.stream().anyMatch(p -> Boolean.TRUE.equals(p.get("player"))));
            assertTrue(people.stream().noneMatch(p -> String.valueOf(p).contains("Codex Guild")));
        } finally {
            contentStore.findMembershipsByActorId(playerId).stream()
                    .filter(m -> "m_cx_1".equals(m.getId())).forEach(contentStore::deleteMembership);
            contentStore.findTextBlockByOwnerIdAndField("i_cx_token", "lore").ifPresent(contentStore::deleteTextBlock);
            actorRepo.delete(faction);
            actorRepo.delete(city);
            actorRepo.delete(province);
            actorRepo.delete(unseen);
        }
    }

    @Test
    void invalidFactJsonRetriesAndKeepsRequestContext() throws Exception {
        scriptedLlm.enqueue(
                "this is not json",
                factResponse(Map.of("time", "+10m")),
                narrativeResponse("You proceed carefully."),
                "{\"time\":\"+10m\"}",
                "{\"pass\":true}");
        Map<String, Object> result = pipeline.run("try again with context");
        assertEquals(1, result.get("turnNo"));
        assertTrue(String.valueOf(result.get("narration")).contains("proceed"));
        assertTrue(scriptedLlm.prompts().stream().anyMatch(p -> p.contains("必须只输出一个 JSON 对象")),
                "事实层非法 JSON 重试时应保留上下文并追加明确 JSON 约束");
    }

    @Test
    void newActorWithExplicitTemplateUsesSelectedTransientTemplate() throws Exception {
        Map<String, Object> deltas = new LinkedHashMap<>();
        deltas.put("time", "+10m");
        deltas.put("new_actors", List.of(Map.of("name", "TplGuest", "role", "visitor", "template", "t_passerby_gb")));
        scriptTurn(factResponse(deltas), "A British visitor asks for directions.");
        pipeline.run("greet the visitor");

        Actor guest = actorRepo.findByName("TplGuest").orElseThrow();
        assertEquals(List.of("t_passerby_gb"), guest.getTemplates());
        assertEquals("t_passerby_gb", guest.getData().get("template"));
        assertTrue(Boolean.TRUE.equals(guest.getData().get("transient")));
    }

    @Test
    void tempFollowerUsesTemplateSurvivesWhileWithAndExpiresAfterGone() throws Exception {
        String templateId = contentStore.findAllTemplates().stream()
                .filter(t -> Boolean.TRUE.equals(t.getData().get("transientBase")))
                .map(Template::getId).findFirst().orElseThrow();

        Map<String, Object> deltas = new LinkedHashMap<>();
        deltas.put("time", "+10m");
        deltas.put("new_actors", List.of(Map.of("name", "TempFollower", "role", "porter")));
        deltas.put("party_status", Map.of("TempFollower", Map.of("mode", "with", "where", "leading the way")));
        deltas.put("newEvents", List.of(Map.of("summary", "hired TempFollower", "witnessed_by", List.of(playerId))));
        scriptTurn(factResponse(deltas), "You hire TempFollower to guide you.");
        pipeline.run("hire TempFollower");

        Actor follower = actorRepo.findByName("TempFollower").orElseThrow();
        assertTrue(Boolean.TRUE.equals(follower.getData().get("transient")));
        assertTrue(follower.getTemplates().contains(templateId));
        Map<?, ?> pst = (Map<?, ?>) saveRepo.find(TurnPipeline.SLOT).orElseThrow().getData().get("partyStatus");
        assertEquals("with", ((Map<?, ?>) pst.get("TempFollower")).get("mode"));
        assertEquals("leading the way", ((Map<?, ?>) pst.get("TempFollower")).get("where"));

        // 3 turns unseen, protected by mode=with
        for (int i = 0; i < 3; i++) {
            scriptTurn(factResponse(Map.of()), "You walk along the river.");
            pipeline.run("continue walking");
        }
        assertTrue(actorRepo.findByName("TempFollower").isPresent());

        // dismiss: where starts with left -> normalized to gone
        scriptTurn(factResponse(Map.of("party_status",
                        Map.of("TempFollower", Map.of("mode", "away", "where", "left (sent home)")))),
                "You thank TempFollower and send him home.");
        pipeline.run("dismiss TempFollower");
        Map<?, ?> afterGone = (Map<?, ?>) saveRepo.find(TurnPipeline.SLOT).orElseThrow().getData().get("partyStatus");
        assertFalse(afterGone.containsKey("TempFollower"));
        assertTrue(actorRepo.findByName("TempFollower").isPresent());

        // 3 turns after gone -> expired
        for (int i = 0; i < 3; i++) {
            scriptTurn(factResponse(Map.of()), "You keep investigating alone.");
            pipeline.run("keep investigating");
        }
        assertTrue(actorRepo.findByName("TempFollower").isEmpty());
    }

    @Test
    void invalidFactsRetriedAndPlayerActorNormalized() throws Exception {
        String bad = "{\"facts\":[{\"actor\":\"anonymous\",\"did\":\"walked\"}],\"deltas\":{}}";
        String good;
        try {
            good = om.writeValueAsString(Map.of(
                    "facts", List.of(Map.of("actor", playerName, "did", "investigated", "result", "found a clue", "visible", "full")),
                    "deltas", Map.of("time", "+10m")));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        scriptedLlm.enqueue(bad, good, narrativeResponse("You investigate and find a clue."), "{\"time\":\"+10m\"}", "{\"pass\":true}");

        Map<String, Object> result = pipeline.run("gather clues");
        List<?> facts = (List<?>) result.get("facts");
        Map<?, ?> f0 = (Map<?, ?>) facts.get(0);
        assertEquals(playerId, f0.get("actor"));
        assertEquals(playerName, f0.get("name"));
        assertEquals(6, scriptedLlm.calls());
        assertTrue(scriptedLlm.prompts().get(1).contains("anonymous"));
        assertTrue(scriptedLlm.transactionFlags().stream().noneMatch(Boolean::booleanValue),
                "LLM calls must run outside database transactions");
    }

    @Test
    void partyStatusPersistsAcrossTurnsAndShowsInBothContexts() throws Exception {
        SaveState initial = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        Actor local = partyActors(initial).stream().filter(a -> !ActorData.of(a).remote()).findFirst().orElseThrow();

        scriptTurn(factResponse(Map.of("party_status",
                        Map.of(local.getName(), Map.of("mode", "away", "where", "guarding the station")))),
                "You leave " + local.getName() + " at the station.");
        pipeline.run("split up");

        Map<?, ?> pst = (Map<?, ?>) saveRepo.find(TurnPipeline.SLOT).orElseThrow().getData().get("partyStatus");
        assertEquals("away", ((Map<?, ?>) pst.get(local.getName())).get("mode"));

        scriptTurn(factResponse(Map.of()), "You head to the depot alone.");
        pipeline.run("go to depot");

        List<String> prompts = scriptedLlm.prompts();
        String factsPrompt = prompts.stream().filter(p -> p.contains("事实层 GM") || p.contains("Facts-layer GM"))
                .reduce((a, b) -> b).orElseThrow();
        assertTrue(factsPrompt.contains("- " + local.getName() + "（" + local.getId() + "）："));
        assertTrue(factsPrompt.contains("不在身边：guarding the station"));
        String narrativeReview = prompts.stream().filter(p -> p.contains("叙事与可玩性审校")).findFirst().orElseThrow();
        assertTrue(narrativeReview.contains("【队伍随行状态】"));
        assertTrue(narrativeReview.contains("- " + local.getName() + "：不在身边：guarding the station"));

        pipeline.reset();
        SaveState after = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertFalse(after.getData().containsKey("partyStatus"));
        assertFalse(after.getData().containsKey("followers"));
        assertFalse(after.getData().containsKey("followersDefault"));
    }

    @Test
    void eventReactionsApplyFlagsFactsAffinityAndIntents() throws Exception {
        SaveState st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        List<?> party = (List<?>) st.getData().get("party");
        Actor ally = actorRepo.findById(String.valueOf(party.get(0))).orElseThrow();

        Map<String, Object> effects = new LinkedHashMap<>();
        effects.put("flags", Map.of("reacted_flag", true));
        effects.put("facts", List.of("Reaction fact"));
        effects.put("affinity", Map.of(ally.getName(), 2));
        effects.put("intents", List.of(Map.of(
                "owner", ally.getName(), "goal", "Reaction task",
                "steps", List.of("s1", "s2"), "minutesPerStep", 30)));
        effects.put("notice", "Reaction notice");
        Map<String, Object> rule = new LinkedHashMap<>();
        rule.put("id", "rx_test");
        rule.put("when", Map.of("eventContains", "TriggerEvent"));
        rule.put("effects", effects);
        st.getData().put("eventReactions", List.of(rule));
        saveRepo.save(st);

        Map<String, Object> deltas = new LinkedHashMap<>();
        deltas.put("newEvents", List.of(Map.of(
                "summary", "TriggerEvent happened", "witnessed_by", List.of(playerId))));
        scriptTurn(factResponse(deltas), "TriggerEvent happened.");
        pipeline.run("act");

        SaveState after = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertEquals(true, ((Map<?, ?>) after.getData().get("flags")).get("reacted_flag"));
        assertTrue(((List<?>) after.getData().get("facts")).contains("Reaction fact"));
        Map<?, ?> intents = (Map<?, ?>) after.getData().get("intents");
        assertNotNull(intents);
        assertTrue(intents.values().stream().anyMatch(v -> v instanceof Map<?, ?> m
                && "Reaction task".equals(m.get("goal"))));
        assertTrue(attitudeRepo.findAll().stream().anyMatch(a -> ally.getId().equals(a.getObserverId())
                && Math.abs(a.getSentiment() - 2.0) < 1e-9));
        assertTrue(((List<?>) after.getData().get("reactionNotices")).stream()
                .anyMatch(x -> String.valueOf(x).contains("Reaction notice")));
    }

    @Test
    void endingFlagWithoutEvidenceIsDropped() throws Exception {
        Map<String, Object> deltas = new LinkedHashMap<>();
        deltas.put("time", "+10m");
        deltas.put("flags", Map.of("brief_delivered", true));
        scriptTurn(factResponse(deltas), "You fill out some paperwork at the town office.");
        Map<String, Object> result = pipeline.run("fill forms");
        assertNull(result.get("ending"));
        SaveState after = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        Object flags = after.getData().get("flags");
        assertTrue(!(flags instanceof Map<?, ?> m) || !Boolean.TRUE.equals(m.get("brief_delivered")));
    }

    @Test
    void publicResponseDropsHiddenFactsAndPrompt() throws Exception {
        String factJson = om.writeValueAsString(Map.of(
                "facts", List.of(
                        Map.of("actor", playerId, "name", playerName, "did", "SeenAction", "visible", "full"),
                        Map.of("actor", playerId, "name", playerName, "did", "HiddenSecret", "visible", "hidden")),
                "deltas", Map.of("time", "+10m")));
        scriptTurn(factJson, "You see the visible result.");
        Map<String, Object> result = pipeline.run("look around");
        assertFalse(result.containsKey("prompt"));
        List<?> facts = (List<?>) result.get("facts");
        assertEquals(1, facts.size());
        assertFalse(String.valueOf(facts).contains("HiddenSecret"));
    }

    @Test
    void invalidNarrationAfterRetryFailsTurn() {
        String tooLong = "x".repeat(601);
        scriptedLlm.enqueue(factResponse(Map.of()), narrativeResponse(tooLong), narrativeResponse(tooLong));
        assertThrows(IllegalStateException.class, () -> pipeline.run("act"));
        assertEquals(3, scriptedLlm.calls());
        SaveState saved = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertEquals(0, SaveStateData.of(saved).turnNo(), "叙事阶段失败时不得推进回合");
        assertFalse(Files.exists(runtimePaths.secretsDir().resolve("secret-access.log")),
                "失败回合不应写入 secret-access.log");
    }

    @Test
    void lockedFactGuardRewriteFailureBlocksTurn() {
        WorldFact locked = WorldFact.builder().id("wf_lock_fail").text("Locked truth")
                .lockedUntil("n_future_lock").keywords("秘密词").build();
        contentStore.saveWorldFact(locked);
        try {
            scriptedLlm.enqueue(factResponse(Map.of("time", "+10m")),
                    narrativeResponse("他低声说出秘密词。"),
                    narrativeResponse("他仍然说出秘密词。"));
            assertThrows(IllegalStateException.class, () -> pipeline.run("act"));
            assertEquals(3, scriptedLlm.calls(), "硬检查重写失败后应阻断，不再进入记录/审校");
            SaveState saved = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
            assertEquals(0, SaveStateData.of(saved).turnNo(), "锁定事实硬检查失败不得落库回合状态");
        } finally {
            contentStore.findWorldFactById("wf_lock_fail").ifPresent(contentStore::deleteWorldFact);
        }
    }

    @Test
    void summaryOnlyUsesPlayerWitnessedEvents() throws Exception {
        Event hidden = Event.builder().id("e_hidden_sum").day(1).hour(8).minute(0)
                .regionId("r_munich").summary("HIDDEN_SUMMARY_SHOULD_NOT_LEAK")
                .importance(0.5).scope(Scope.LOCAL).turnNo(0).build();
        eventRepo.save(hidden);
        try {
            for (int i = 1; i <= 10; i++) {
                assertNotNull(pipeline.run("action " + i).get("narration"));
            }
            assertNotNull(saveRepo.find(TurnPipeline.SLOT).orElseThrow().getData().get("summary"));
            assertTrue(scriptedLlm.prompts().stream().noneMatch(p -> p.contains("HIDDEN_SUMMARY_SHOULD_NOT_LEAK")),
                    "未被玩家目击的事件摘要不得进入玩家可见摘要生成上下文");
        } finally {
            eventRepo.deleteById("e_hidden_sum");
        }
    }

    @Test
    void reviewRewriteRunsSecondReviewByDefault() throws Exception {
        String failReview = "{\"pass\":false,\"violations\":[{\"rule\":\"R1\",\"quote\":\"First draft\",\"reason\":\"bad\"}],\"fix_hint\":\"rewrite\"}";
        scriptedLlm.enqueue(factResponse(Map.of()), narrativeResponse("First draft."), "{\"time\":\"+10m\"}",
                failReview, "{\"pass\":true}",
                narrativeResponse("Rewritten draft."), "{\"time\":\"+10m\"}", "{\"pass\":true}", "{\"pass\":true}");
        Map<String, Object> result = pipeline.run("act");
        assertEquals("Rewritten draft.", result.get("narration"));
        assertEquals(9, scriptedLlm.calls());
        assertTrue(scriptedLlm.prompts().stream().anyMatch(p -> p.contains("叙事与可玩性审校") && p.contains("Rewritten draft.")));
    }

    @Test
    void reviewRewriteBlocksTurnWhenSecondReviewRejects() {
        String failReview = "{\"pass\":false,\"violations\":[{\"rule\":\"R1\",\"quote\":\"First draft\",\"reason\":\"bad\"}],\"fix_hint\":\"rewrite\"}";
        scriptedLlm.enqueue(factResponse(Map.of()), narrativeResponse("First draft."), "{\"time\":\"+10m\"}",
                failReview, "{\"pass\":true}",
                narrativeResponse("Rewritten draft."), "{\"time\":\"+10m\"}", failReview, "{\"pass\":true}");
        assertThrows(IllegalStateException.class, () -> pipeline.run("act"));
        SaveState saved = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertEquals(0, SaveStateData.of(saved).turnNo(), "二次审校失败时不得落库回合状态");
    }

    @Test
    void reviewSingleGroupFailureBlocksTurn() {
        scriptedLlm.enqueue(factResponse(Map.of()), narrativeResponse("First draft."), "{\"time\":\"+10m\"}",
                "not-json-review", "{\"pass\":true}");
        assertThrows(IllegalStateException.class, () -> pipeline.run("act"));
        SaveState saved = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertEquals(0, SaveStateData.of(saved).turnNo(), "任一必需审校组缺失时都必须阻断落库");
    }

    @Test
    void lockedFactGuardNormalizesNarrationAndRewrites() throws Exception {
        WorldFact locked = WorldFact.builder().id("wf_lock_norm").text("Locked truth")
                .lockedUntil("n_future_lock").keywords("秘密词").build();
        contentStore.saveWorldFact(locked);
        try {
            scriptedLlm.enqueue(factResponse(Map.of("time", "+10m")),
                    narrativeResponse("他低声说出秘 密 词。"),
                    narrativeResponse("安全叙事内容。"),
                    "{\"time\":\"+10m\"}", "{\"pass\":true}", "{\"pass\":true}");
            Map<String, Object> result = pipeline.run("act");
            assertEquals("安全叙事内容。", result.get("narration"));
            assertEquals(6, scriptedLlm.calls(), "锁定事实归一化命中后应触发 narrative_hard_rewrite");
        } finally {
            contentStore.findWorldFactById("wf_lock_norm").ifPresent(contentStore::deleteWorldFact);
        }
    }

    @Test
    void lockedFactGuardChecksOptionTexts() throws Exception {
        WorldFact locked = WorldFact.builder().id("wf_lock_opt").text("Locked truth")
                .lockedUntil("n_future_lock").keywords("禁选项").build();
        contentStore.saveWorldFact(locked);
        try {
            String unsafeOptions = om.writeValueAsString(Map.of(
                    "narration", "安全的叙事。",
                    "options", List.of(Map.of("kind", "talk", "text", "说出 禁 选 项"))));
            scriptedLlm.enqueue(factResponse(Map.of("time", "+10m")), unsafeOptions,
                    narrativeResponse("选项已重写。"),
                    "{\"time\":\"+10m\"}", "{\"pass\":true}", "{\"pass\":true}");
            Map<String, Object> result = pipeline.run("act");
            assertEquals("选项已重写。", result.get("narration"));
            assertEquals(6, scriptedLlm.calls(), "锁定事实命中选项文本时也应触发硬重写");
        } finally {
            contentStore.findWorldFactById("wf_lock_opt").ifPresent(contentStore::deleteWorldFact);
        }
    }

    @Test
    void reviewNullBlocksTurn() {
        scriptedLlm.enqueue(factResponse(Map.of()), narrativeResponse("First draft."), "{\"time\":\"+10m\"}",
                "not-json-review", "also-not-json-review");
        assertThrows(IllegalStateException.class, () -> pipeline.run("act"));
        SaveState saved = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertEquals(0, SaveStateData.of(saved).turnNo(), "审校无有效结果时不得跳过审校直接落库");
    }

    @Test
    void storyPipelineRejectsNonStoryModeWithoutAdvancingTurn() {
        SaveState st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        SaveStateData.of(st).gameSession(GameSessionState.story().enterCombat("enc_test"));
        saveRepo.save(st);

        assertThrows(IllegalStateException.class, () -> pipeline.run("act while in combat"));
        assertEquals(0, scriptedLlm.calls(), "非故事模式应在调用 LLM 前阻断");
        SaveState saved = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertEquals(GameMode.COMBAT, SaveStateData.of(saved).gameMode());
        assertEquals(0, SaveStateData.of(saved).turnNo());
    }

    @Test
    void resetRestoresInitialBeliefsAndClearsLastFacts() throws Exception {
        List<Belief> initial = beliefRepo.findByHolderId(playerId);
        assertFalse(initial.isEmpty());
        Belief picked = initial.get(0);
        double originalCertainty = picked.getCertainty();
        TruthValue originalTruth = picked.getTruthValue();

        Map<String, Object> existingUpdate = new LinkedHashMap<>();
        existingUpdate.put("actor", playerId);
        existingUpdate.put("text", picked.getText());
        existingUpdate.put("certainty", 0.1);
        existingUpdate.put("truth", "FALSE");
        Map<String, Object> newUpdate = new LinkedHashMap<>();
        newUpdate.put("actor", playerId);
        newUpdate.put("text", "Runtime belief");
        newUpdate.put("certainty", 0.9);
        newUpdate.put("truth", "TRUE");
        Map<String, Object> deltas = new LinkedHashMap<>();
        deltas.put("belief_updates", List.of(existingUpdate, newUpdate));

        scriptTurn(factResponse(deltas), "You form a new belief.");
        pipeline.run("test belief");

        List<Belief> afterTurn = beliefRepo.findByHolderId(playerId);
        assertTrue(afterTurn.stream().anyMatch(b -> b.getText().equals("Runtime belief")));
        assertTrue(afterTurn.stream().anyMatch(b -> b.getText().equals(picked.getText())
                && Math.abs(b.getCertainty() - 0.1) < 1e-6));
        assertTrue(saveRepo.find(TurnPipeline.SLOT).orElseThrow().getData().containsKey("lastFacts"));
        SaveState beforeReset = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        SaveStateData.of(beforeReset).gameSession(GameSessionState.story().enterCombat("enc_test"));
        saveRepo.save(beforeReset);
        assertEquals(GameMode.COMBAT, SaveStateData.of(saveRepo.find(TurnPipeline.SLOT).orElseThrow()).gameMode());

        pipeline.reset();
        SaveState afterResetState = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertEquals(GameMode.STORY, SaveStateData.of(afterResetState).gameMode(),
                "reset 应将活动循环恢复为 STORY");
        assertEquals(GameSessionState.story(), SaveStateData.of(afterResetState).gameSession());
        List<Belief> afterReset = beliefRepo.findByHolderId(playerId);
        assertFalse(afterReset.stream().anyMatch(b -> b.getText().equals("Runtime belief")));
        assertEquals(initial.size(), afterReset.size());
        Belief restored = afterReset.stream().filter(b -> b.getText().equals(picked.getText())).findFirst().orElseThrow();
        assertEquals(originalCertainty, restored.getCertainty(), 1e-9);
        assertEquals(originalTruth, restored.getTruthValue());
        assertFalse(saveRepo.find(TurnPipeline.SLOT).orElseThrow().getData().containsKey("lastFacts"));
    }

    @Test
    void summarizeRunsAfterTenTurnsOutsideTransaction() throws Exception {
        for (int i = 1; i <= 9; i++) {
            Map<String, Object> r = pipeline.run("action " + i);
            assertNotNull(r.get("narration"));
        }
        assertFalse(saveRepo.find(TurnPipeline.SLOT).orElseThrow().getData().containsKey("summary"));
        Map<String, Object> tenth = pipeline.run("action 10");
        assertNotNull(tenth.get("narration"));
        assertNotNull(saveRepo.find(TurnPipeline.SLOT).orElseThrow().getData().get("summary"));
        assertTrue(scriptedLlm.transactionFlags().stream().noneMatch(Boolean::booleanValue),
                "Summary LLM call must run outside database transactions");
    }

    @Test
    void nodeAdvancesWhenConfiguredAdvanceFlagIsSet() throws Exception {
        SaveState st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        String arcId = String.valueOf(st.getData().get("activeArc"));
        ArcNode first = arcStore.findNodesByArcIdOrderByOrdAsc(arcId).get(0);
        Map<String, Object> original = first.getTrigger() == null ? new LinkedHashMap<>() : new LinkedHashMap<>(first.getTrigger());
        Map<String, Object> modified = new LinkedHashMap<>(original);
        String flag = "node_advance_test_flag";
        modified.put("advanceAnyFlags", List.of(flag));
        first.setTrigger(modified);
        arcStore.saveNode(first);
        try {
            Map<String, Object> deltas = new LinkedHashMap<>();
            deltas.put("time", "+10m");
            deltas.put("flags", Map.of(flag, true));
            scriptedLlm.enqueue(factResponse(deltas), narrativeResponse("You make clear progress."),
                    "{\"time\":\"+10m\"}", "{\"pass\":true}");
            pipeline.run("advance the main line");

            SaveState after = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
            assertEquals(1, ((Number) after.getData().get("nodeOrd")).intValue(),
                    "advanceAnyFlags 命中时应自动推进节点，不依赖模型手写 advance=true");
        } finally {
            first.setTrigger(original);
            arcStore.saveNode(first);
            pipeline.reset();
        }
    }

    @Test
    void nodeAdvanceKeywordIgnoresNegatedUsage() throws Exception {
        SaveState st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        String arcId = String.valueOf(st.getData().get("activeArc"));
        ArcNode first = arcStore.findNodesByArcIdOrderByOrdAsc(arcId).get(0);
        Map<String, Object> original = first.getTrigger() == null ? new LinkedHashMap<>() : new LinkedHashMap<>(first.getTrigger());
        Map<String, Object> modified = new LinkedHashMap<>(original);
        modified.put("advanceAnyKeywords", List.of("开枪"));
        first.setTrigger(modified);
        arcStore.saveNode(first);
        try {
            scriptedLlm.enqueue(factResponse(Map.of("time", "+10m")), narrativeResponse("他压着枪，没有开枪，只是继续等待。"),
                    "{\"time\":\"+10m\"}", "{\"pass\":true}");
            pipeline.run("hold fire");
            assertEquals(0, ((Number) saveRepo.find(TurnPipeline.SLOT).orElseThrow()
                    .getData().get("nodeOrd")).intValue(), "否定句里的关键词不应触发节点推进");

            scriptedLlm.enqueue(factResponse(Map.of("time", "+10m")), narrativeResponse("他开枪击中了目标。"),
                    "{\"time\":\"+10m\"}", "{\"pass\":true}");
            pipeline.run("fire");
            assertEquals(1, ((Number) saveRepo.find(TurnPipeline.SLOT).orElseThrow()
                    .getData().get("nodeOrd")).intValue());
        } finally {
            first.setTrigger(original);
            arcStore.saveNode(first);
            pipeline.reset();
        }
    }

    @Test
    void hiddenEventWitnessListDoesNotGivePlayerMemoryOrAccess() throws Exception {
        SaveState st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        Actor ally = partyActors(st).stream().filter(a -> !ActorData.of(a).remote()).findFirst().orElseThrow();
        String summary = "HiddenOffscreenEventOnlyAllyKnows";
        Map<String, Object> deltas = new LinkedHashMap<>();
        deltas.put("time", "+10m");
        deltas.put("newEvents", List.of(Map.of("summary", summary, "witnessed_by", List.of(ally.getId()))));
        scriptTurn(factResponse(deltas), "Nothing unusual happens here.");
        Map<String, Object> result = pipeline.run("wait quietly");

        List<String> publicEventIds = (List<String>) result.get("events");
        assertTrue(publicEventIds.isEmpty(), "玩家未目击的事件不应出现在公开 turn 响应的 events 中");
        String eventId = eventRepo.findEventActorsByActorId(ally.getId()).stream()
                .filter(e -> eventRepo.findById(e.getEventId()).map(ev -> summary.equals(ev.getSummary())).orElse(false))
                .map(e -> e.getEventId()).findFirst().orElseThrow();
        assertTrue(eventRepo.findEventActorsByActorId(ally.getId()).stream().anyMatch(e -> eventId.equals(e.getEventId())));
        assertTrue(eventRepo.findEventActorsByActorId(playerId).stream().noneMatch(e -> eventId.equals(e.getEventId())),
                "玩家没被列为目击者时不能自动成为事件参与者");
        assertTrue(memoryRepo.findByActorIdOrderBySalienceDesc(playerId).stream()
                .noneMatch(m -> summary.equals(m.getNote()) || String.valueOf(m.getNote()).contains(summary)));
        assertTrue(memoryRepo.findByActorIdOrderBySalienceDesc(ally.getId()).stream()
                .anyMatch(m -> String.valueOf(m.getNote()).contains(summary)));
    }

    @Test
    void offscreenAgendaAdvancesForAbsentCharacterAndResetClearsProgress() throws Exception {
        SaveState st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        Actor remote = partyActors(st).stream().filter(actor -> ActorData.of(actor).remote()).findFirst().orElseThrow();
        Map<String, Object> deltas = new LinkedHashMap<>();
        deltas.put("time", "+2h");
        scriptedLlm.enqueue(factResponse(deltas), narrativeResponse("You wait and watch the street."),
                "{\"time\":\"+10m\"}", "{\"pass\":true}");
        pipeline.run("wait quietly");

        SaveState after = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertTrue(after.getData().get("agendaProgress") instanceof Map<?, ?> ap && ap.containsKey(remote.getId()),
                "不在场/远程角色应推进自己的 agenda");
        assertTrue(after.getData().get("offscreenNotices") instanceof List<?> notices && !notices.isEmpty());
        assertTrue(eventRepo.findAll().stream().anyMatch(e -> e.getSummary() != null
                && e.getSummary().contains("【幕后】") && e.getSummary().contains(remote.getName())));

        pipeline.reset();
        SaveState reset = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertFalse(reset.getData().containsKey("agendaProgress"));
        assertFalse(reset.getData().containsKey("offscreenNotices"));
    }

    @Test
    void reviewerPatchCorrectsDeltasAndFactsWithoutRewrite() throws Exception {
        Map<String, Object> review = new LinkedHashMap<>();
        review.put("pass", true);
        review.put("deltas_patch", Map.of(
                "flags", Map.of("reviewer_patched_flag", true),
                "new_facts", List.of("Reviewer corrected world fact"),
                "advance", true));
        review.put("facts_patch", List.of(Map.of(
                "index", 0,
                "visible", "partial",
                "player_sees", "Only a blurred figure was seen")));
        scriptedLlm.enqueue(factResponse(Map.of("time", "+10m")), narrativeResponse("A short narration."),
                "{\"time\":\"+10m\"}", om.writeValueAsString(review));
        Map<String, Object> result = pipeline.run("look around");

        assertEquals(5, scriptedLlm.calls(), "pass=true 带 patch 时不需要重写叙事");
        assertEquals("A short narration.", result.get("narration"));
        assertEquals(0, ((List<?>) result.get("facts")).size(), "facts_patch 改为 partial 后不再出现在公开 full 事实中");
        SaveState after = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertEquals(true, ((Map<?, ?>) after.getData().get("flags")).get("reviewer_patched_flag"));
        assertTrue(((List<?>) after.getData().get("facts")).contains("Reviewer corrected world fact"));
        assertEquals(1, ((Number) after.getData().get("nodeOrd")).intValue(), "审校 patch 的 advance=true 应推进节点");
        List<Map<String, Object>> lastFacts = (List<Map<String, Object>>) after.getData().get("lastFacts");
        assertEquals("partial", lastFacts.get(0).get("visible"));
        assertEquals("Only a blurred figure was seen", lastFacts.get(0).get("player_sees"));
        assertTrue(((List<?>) lastFacts.get(0).get("perceived_by")).contains(playerId));
    }

    @Test
    void reviewerRunsAsTwoScopedGroupsAndMergesPatches() throws Exception {
        String narrativeReview = om.writeValueAsString(Map.of("pass", true,
                "deltas_patch", Map.of("flags", Map.of("narrative_review_flag", true))));
        String knowledgeReview = om.writeValueAsString(Map.of("pass", true,
                "deltas_patch", Map.of("flags", Map.of("knowledge_review_flag", true))));
        scriptedLlm.enqueue(factResponse(Map.of("time", "+10m")), narrativeResponse("A short narration."),
                "{\"time\":\"+10m\"}", narrativeReview, knowledgeReview);
        pipeline.run("look around");

        assertEquals(5, scriptedLlm.calls(), "facts + narrative + recorder + two reviewer groups");
        Map<?, ?> flags = (Map<?, ?>) saveRepo.find(TurnPipeline.SLOT).orElseThrow().getData().get("flags");
        assertEquals(true, flags.get("narrative_review_flag"));
        assertEquals(true, flags.get("knowledge_review_flag"));
        List<String> prompts = scriptedLlm.prompts();
        String knowledgePrompt = prompts.stream().filter(p -> p.contains("知识边界与泄密审校")).findFirst().orElseThrow();
        String narrativePrompt = prompts.stream().filter(p -> p.contains("叙事与可玩性审校")).findFirst().orElseThrow();
        assertTrue(knowledgePrompt.contains("【角色 Agent 台词与动作"));
        assertFalse(knowledgePrompt.contains("【敌方动向"), "knowledge reviewer should not receive narrative-only context");
        assertTrue(narrativePrompt.contains("【事实层清单"));
        assertFalse(narrativePrompt.contains("【角色知识"), "narrative reviewer should not receive full character knowledge");
    }

    @Test
    void reviewerPatchFromFirstReviewSurvivesStrictRewrite() throws Exception {
        String failReview = om.writeValueAsString(Map.of(
                "pass", false,
                "violations", List.of(Map.of("rule", "R8", "quote", "First draft", "reason", "bad")),
                "fix_hint", "rewrite",
                "deltas_patch", Map.of("flags", Map.of("reviewer_flag_from_first", true), "not_allowed", 1)));
        scriptedLlm.enqueue(factResponse(Map.of("time", "+10m")), narrativeResponse("First draft."),
                "{\"time\":\"+10m\"}", failReview, "{\"pass\":true}",
                narrativeResponse("Rewritten draft."), "{\"time\":\"+10m\"}",
                "{\"pass\":true}", "{\"pass\":true}");
        Map<String, Object> result = pipeline.run("act");

        assertEquals(9, scriptedLlm.calls());
        assertEquals("Rewritten draft.", result.get("narration"));
        Map<?, ?> flags = (Map<?, ?>) saveRepo.find(TurnPipeline.SLOT).orElseThrow().getData().get("flags");
        assertEquals(true, flags.get("reviewer_flag_from_first"), "第一次审校的 patch 应在二次审校重写后保留");
        assertFalse(flags.containsKey("not_allowed"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void sceneResponseRestoresLatestNarrationOptionsAndHistoryAfterReload() throws Exception {
        scriptTurn(factResponse(Map.of("time", "+10m")), "First turn narration.");
        pipeline.run("first action");
        scriptTurn(factResponse(Map.of("time", "+10m")), "Second turn narration.");
        pipeline.run("second action");

        SaveState st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertEquals("Second turn narration.", st.getData().get("lastNarration"));
        assertFalse(((List<?>) st.getData().get("lastOptions")).isEmpty());
        List<Map<String, Object>> history = (List<Map<String, Object>>) st.getData().get("recentTurns");
        assertEquals(2, history.size());
        assertEquals("first action", history.get(0).get("input"));
        assertEquals("First turn narration.", history.get(0).get("narration"));
        assertEquals("second action", history.get(1).get("input"));

        // 快照只保存运行时表；静态表不进入快照包
        Path snap = runtimePaths.snapshotsDir().resolve("turn-0002");
        assertTrue(Files.exists(snap.resolve("save_state.json")));
        assertTrue(Files.exists(snap.resolve("actors.json")));
        assertTrue(Files.exists(snap.resolve("arcs.json")));
        for (String staticFile : List.of("arc_nodes.json", "world_facts.json", "templates.json",
                "text_blocks.json", "memberships.json", "org_knowledge.json")) {
            assertFalse(Files.exists(snap.resolve(staticFile)), "静态表不应进入快照：" + staticFile);
        }

        Map<String, Object> scene = playerReadController.scene();
        assertEquals(2, ((Number) scene.get("turnNo")).intValue());
        assertEquals("Second turn narration.", scene.get("narration"));
        assertEquals("Second turn narration.", scene.get("scene"));
        List<Map<String, Object>> options = (List<Map<String, Object>>) scene.get("options");
        assertFalse(options.isEmpty(), "刷新后应返回上一回合的真实选项而不是开局节点选项");
        assertEquals("Push forward", options.get(0).get("text"));
        List<Map<String, Object>> restoredHistory = (List<Map<String, Object>>) scene.get("history");
        assertEquals(2, restoredHistory.size());
        assertEquals("First turn narration.", restoredHistory.get(0).get("narration"));

        pipeline.reset();
        Map<String, Object> fresh = playerReadController.scene();
        assertEquals(0, ((Number) fresh.get("turnNo")).intValue());
        assertTrue(((List<?>) fresh.get("history")).isEmpty());
        assertFalse(((List<?>) fresh.get("options")).isEmpty());
        SaveState reset = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertFalse(reset.getData().containsKey("recentTurns"));
        assertFalse(reset.getData().containsKey("lastNarration"));
        assertFalse(reset.getData().containsKey("lastOptions"));
    }

    @Test
    void concurrentTurnsAreSerialized() throws Exception {
        scriptedLlm.setDelayMs(40);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch start = new CountDownLatch(1);
            Future<Map<String, Object>> f1 = pool.submit(() -> {
                start.await();
                return pipeline.run("concurrent action one");
            });
            Future<Map<String, Object>> f2 = pool.submit(() -> {
                start.await();
                return pipeline.run("concurrent action two");
            });
            start.countDown();
            Map<String, Object> r1 = f1.get(15, TimeUnit.SECONDS);
            Map<String, Object> r2 = f2.get(15, TimeUnit.SECONDS);
            assertNotNull(r1.get("narration"));
            assertNotNull(r2.get("narration"));
        } finally {
            pool.shutdownNow();
        }
        SaveState st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertEquals(2, ((Number) st.getData().get("turnNo")).intValue());
        assertEquals(1, st.getDay());
        assertEquals(8, st.getHour());
        assertEquals(20, st.getMinute());
    }

    @Test
    void runWithListenerEmitsStageProgressAndFinalNarrationOnlyInResult() throws Exception {
        scriptTurn(factResponse(Map.of("time", "+10m")), "审校后一次性展示的叙事内容。");
        List<String> stages = new ArrayList<>();
        TurnListener listener = new TurnListener() {
            @Override
            public void onStage(String stage) {
                stages.add(stage);
            }
        };
        Map<String, Object> res = pipeline.run("测试阶段进度行动", listener);
        assertEquals("审校后一次性展示的叙事内容。", res.get("narration"));
        assertTrue(stages.containsAll(List.of("preparing", "facts", "characters", "narrative", "state", "review", "apply")),
                "stages=" + stages);
    }

    @Test
    void antiStallDirectiveIsInjectedWhenRepeatedBlockDetected() throws Exception {
        SaveState st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        Map<String, Object> guard = new LinkedHashMap<>();
        guard.put("blockedStreak", 2);
        guard.put("repeatInputCount", 2);
        guard.put("lastBlockedActorName", "TestNpc");
        guard.put("lastInputKey", "same");
        st.getData().put("stallGuard", guard);
        saveRepo.save(st);

        scriptTurn(factResponse(Map.of("time", "+10m")), "A normal narration after anti-stall.");
        pipeline.run("try a different approach");

        assertTrue(scriptedLlm.prompts().stream().anyMatch(p -> p.contains("【ANTI-STALL 防卡死指令】")),
                "GM prompt should contain ANTI-STALL directive");
        assertTrue(scriptedLlm.prompts().stream().anyMatch(p -> p.contains("TestNpc") && p.contains("pass=false")),
                "reviewer prompt should contain anti-stall review directive");
        SaveState after = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        assertTrue(after.getData().get("stallGuard") instanceof Map<?, ?>,
                "stallGuard state should remain persisted after the turn");
    }

    @Test
    void dynamicRuleLikeFactsAreCappedToPreventGoalpostMoving() throws Exception {
        Map<String, Object> deltas = new LinkedHashMap<>();
        deltas.put("time", "+10m");
        deltas.put("new_facts", List.of(
                "测试货场：必须先到登记处盖章才能进入。",
                "测试货场：还须本人到场认签才放行。"));
        scriptTurn(factResponse(deltas), "A quiet turn.");
        pipeline.run("wait quietly");
        SaveState after = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        List<String> facts = (List<String>) after.getData().get("facts");
        assertTrue(facts.contains("测试货场：必须先到登记处盖章才能进入。"));
        assertFalse(facts.contains("测试货场：还须本人到场认签才放行。"),
                "second rule-like new_fact in same save should be ignored");
    }

    @Test
    public void actorLocationsSideQuestsAndGatesAreAppliedByEngine() throws Exception {
        Map<String, Object> d1 = new LinkedHashMap<>();
        d1.put("time", "+10m");
        d1.put("new_actors", List.of(Map.of("name", "TestGiver", "role", "clerk")));
        d1.put("actor_locations", Map.of("TestGiver", Map.of("regionId", "r_munich", "location", "test lane")));
        d1.put("gates", List.of(Map.of(
                "npc", "TestGiver",
                "target", "test ledger",
                "requirement", Map.of("type", "flag", "value", "gate_ready"))));
        d1.put("side_quests", List.of(Map.of(
                "title", "Test Quest",
                "giver", "TestGiver",
                "goal", "Complete test objective",
                "steps", List.of("step one", "step two"),
                "completion", Map.of("type", "flag", "value", "quest_ready"),
                "successResult", "Quest succeeded",
                "failureResult", "Quest failed",
                "successFlags", Map.of("quest_reward_flag", true))));
        scriptTurn(factResponse(d1), "A new optional task appears.");
        pipeline.run("ask the clerk");

        SaveState after1 = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        Map<?, ?> locations = (Map<?, ?>) after1.getData().get("actorLocations");
        assertNotNull(locations);
        String giverId = actorRepo.findByName("TestGiver").orElseThrow().getId();
        assertEquals("r_munich", ((Map<?, ?>) locations.get(giverId)).get("regionId"));
        Map<?, ?> quests1 = (Map<?, ?>) after1.getData().get("sideQuests");
        assertEquals(1, quests1.size());
        assertEquals("active", ((Map<?, ?>) quests1.values().iterator().next()).get("status"));
        Map<?, ?> gates1 = (Map<?, ?>) after1.getData().get("gates");
        assertEquals(1, gates1.size());
        assertEquals("locked", ((Map<?, ?>) gates1.values().iterator().next()).get("status"));

        Map<String, Object> d2 = new LinkedHashMap<>();
        d2.put("time", "+10m");
        d2.put("flags", Map.of("gate_ready", true, "quest_ready", true));
        scriptTurn(factResponse(d2), "Both conditions are met.");
        pipeline.run("finish the task");

        SaveState after2 = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        Map<?, ?> quests2 = (Map<?, ?>) after2.getData().get("sideQuests");
        Map<?, ?> quest = (Map<?, ?>) quests2.values().iterator().next();
        assertEquals("completed", quest.get("status"));
        assertEquals("Quest succeeded", quest.get("result"));
        assertEquals(true, ((Map<?, ?>) after2.getData().get("flags")).get("quest_reward_flag"));
        Map<?, ?> gates2 = (Map<?, ?>) after2.getData().get("gates");
        assertEquals("open", ((Map<?, ?>) gates2.values().iterator().next()).get("status"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void scheduledEventFiresAtDueGameTimeAndAppearsInTurnResponseAndNextFactsContext() throws Exception {
        Map<String, Object> d1 = new LinkedHashMap<>();
        d1.put("time", "+10m");
        d1.put("scheduled_events", List.of(Map.of(
                "event", "驿站钟声响起",
                "inMinutes", 10,
                "notice", "钟声传遍街道")));
        scriptTurn(factResponse(d1), "第一回合，街道暂时安静。");
        Map<String, Object> res1 = pipeline.run("在街边等待");
        assertTrue(((List<?>) res1.get("scheduledEvents")).isEmpty(), "未到点不应触发");
        SaveState st1 = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        List<Map<String, Object>> pending = (List<Map<String, Object>>) st1.getData().get(ScheduledEventService.KEY);
        assertNotNull(pending);
        assertEquals(1, pending.size());
        assertEquals("pending", pending.get(0).get("status"));

        Map<String, Object> d2 = new LinkedHashMap<>();
        d2.put("time", "+10m");
        scriptTurn(factResponse(d2), "第二回合，钟声响起。");
        Map<String, Object> res2 = pipeline.run("继续等待");
        List<Map<String, Object>> fired = (List<Map<String, Object>>) res2.get("scheduledEvents");
        assertNotNull(fired);
        assertEquals(1, fired.size());
        assertEquals("scheduled", fired.get(0).get("kind"));
        assertEquals("驿站钟声响起", fired.get(0).get("event"));
        assertTrue(String.valueOf(fired.get(0).get("notice")).contains("钟声传遍街道"));
        assertTrue(((List<String>) res2.get("events")).contains(String.valueOf(fired.get(0).get("id"))),
                "玩家目击的定时事件应进入回合 events");
        assertTrue(eventRepo.findAllByOrderByDayDescHourDescMinuteDesc().stream()
                .anyMatch(e -> e.getSummary().contains("【定时事件】驿站钟声响起")));

        // 下一回合事实层上下文应收到定时事件提醒
        Map<String, Object> d3 = new LinkedHashMap<>();
        d3.put("time", "+5m");
        scriptTurn(factResponse(d3), "第三回合，余音未散。");
        pipeline.run("环顾四周");
        assertTrue(scriptedLlm.prompts().stream()
                .anyMatch(p -> p.contains("【定时事件（时间已到") && p.contains("驿站钟声响起")),
                "下一回合事实层上下文应注入到点的定时事件");
    }

    @Test
    void factsGmCanUseReadonlyToolsBeforeFinalJson() throws Exception {
        eventRepo.save(com.wanxiang.engine.domain.event.Event.builder().id("e_tool_test").day(1).hour(8).minute(0)
                .summary("工具检索测试：站后街发现时间脚印").importance(0.5)
                .scope(com.wanxiang.engine.domain.shared.Scope.LOCAL).turnNo(0).build());
        Map<String, Object> deltas = new LinkedHashMap<>();
        deltas.put("time", "+10m");
        deltas.put("flags", Map.of("tool_test_flag", true));
        String toolCall = om.writeValueAsString(Map.of(
                "tools", List.of(Map.of("name", "search_events",
                        "args", Map.of("query", "工具检索测试", "limit", 2)))));
        scriptedLlm.enqueue(toolCall, factResponse(deltas), narrativeResponse("工具查询后的叙事。"), "{\"time\":\"+10m\"}", "{\"pass\":true}");
        pipeline.run("检查历史线索");
        assertEquals(1, SaveStateData.of(saveRepo.find(TurnPipeline.SLOT).orElseThrow()).turnNo());
        assertTrue(scriptedLlm.prompts().stream().anyMatch(p -> p.contains("GM 工具结果") && p.contains("工具检索测试")),
                "事实层应收到工具返回的历史事件结果");
        assertTrue(scriptedLlm.prompts().stream().anyMatch(p -> p.contains("工具查询后的叙事") || p.contains("e_tool_test")),
                "后续阶段应基于工具查询继续");
    }

    @Test
    void playerCombatTriggerEntersCombatWithoutCommittingStoryTurn() throws Exception {
        SaveState st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        SaveStateData data = SaveStateData.of(st);
        String targetId = data.party().stream().filter(id -> !id.equals(playerId)).findFirst().orElseThrow();
        Map<String, Object> deltas = new LinkedHashMap<>();
        deltas.put("time", "+10m");
        deltas.put("combat_start", Map.of("targets", List.of(targetId), "reason", "一言不合"));
        scriptedLlm.enqueue(factResponse(deltas));
        int beforeTurn = data.turnNo();

        Map<String, Object> result = pipeline.run("我对同伴动手");

        assertEquals(Boolean.TRUE, result.get("combatStarted"));
        SaveState after = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        SaveStateData afterData = SaveStateData.of(after);
        assertEquals(GameMode.COMBAT, afterData.gameSession().mode());
        assertNotNull(afterData.combatState());
        assertEquals(targetId, afterData.combatState().combatant(targetId).orElseThrow().actorId());
        assertEquals(beforeTurn, afterData.turnNo(), "触发战斗不提交故事回合、不推进 turnNo");
        assertEquals(1, scriptedLlm.calls(), "事实层触发战斗后不再调用角色/叙事/审校");
    }

    @Test
    void characterAgentCombatInitiationEntersCombatWithoutCommittingStoryTurn() throws Exception {
        SaveState st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        SaveStateData data = SaveStateData.of(st);
        String targetId = data.party().stream().filter(id -> !id.equals(playerId)).findFirst().orElseThrow();
        Map<String, Object> fact = new LinkedHashMap<>();
        fact.put("actor", playerId);
        fact.put("name", playerName);
        fact.put("did", "走近同伴");
        fact.put("result", "对方突然拔刀");
        fact.put("visible", "full");
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("facts", List.of(fact));
        root.put("character_agents", List.of(targetId));
        root.put("deltas", Map.of("time", "+10m"));
        String agentResponse = om.writeValueAsString(Map.of(
                "actor", targetId,
                "speech", "别动！",
                "action", "拔刀扑向对方",
                "combat_initiations", List.of(Map.of(
                        "targets", List.of(playerId),
                        "initiatorAllyIds", List.of(),
                        "targetAllyIds", List.of(),
                        "reason", "先发制人"))));
        scriptedLlm.enqueue(om.writeValueAsString(root), agentResponse);
        int beforeTurn = data.turnNo();

        Map<String, Object> result = pipeline.run("我和同伴说话");

        assertEquals(Boolean.TRUE, result.get("combatStarted"));
        SaveState after = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        SaveStateData afterData = SaveStateData.of(after);
        assertEquals(GameMode.COMBAT, afterData.gameSession().mode());
        assertEquals(targetId, afterData.combatState().combatant(targetId).orElseThrow().actorId());
        assertEquals(playerId, afterData.combatState().combatant(playerId).orElseThrow().actorId());
        assertEquals(beforeTurn, afterData.turnNo());
        assertEquals(2, scriptedLlm.calls(), "只调用事实层和角色 Agent，不进入叙事/审校");
    }
}
