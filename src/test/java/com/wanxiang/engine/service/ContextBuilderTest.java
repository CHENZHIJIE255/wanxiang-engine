package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.arc.Arc;
import com.wanxiang.engine.domain.actor.Belief;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.domain.content.TextBlock;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.store.ArcStore;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.store.ScenarioContentStore;
import com.wanxiang.engine.service.character.CharacterInputBuilder;
import com.wanxiang.engine.service.character.CharacterViewBuilder;
import com.wanxiang.engine.service.context.ContextBuilder;
import com.wanxiang.engine.service.knowledge.KnowledgeBase;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.knowledge.KnowledgeValidator;
import com.wanxiang.engine.service.turn.TurnPipeline;
import com.wanxiang.engine.web.DebugController;
import com.wanxiang.engine.web.PlayerReadController;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.ActorData;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:wanxiang_context_test;DB_CLOSE_DELAY=-1;NON_KEYWORDS=DAY,HOUR,MINUTE",
        "spring.jpa.hibernate.ddl-auto=validate",
        "wanxiang.llm.mock=true"
})
class ContextBuilderTest {

    private static Path runtimeTemp;

    @DynamicPropertySource
    static void runtimeDirs(DynamicPropertyRegistry registry) throws Exception {
        runtimeTemp = Files.createTempDirectory("wanxiang-runtime-context-");
        Path runtimeRoot = runtimeTemp.resolve("runtime");
        Files.createDirectories(runtimeRoot);
        Files.writeString(runtimeRoot.resolve(".active"), "timecop_1924\n");
        registry.add("wanxiang.runtime-dir", runtimeRoot::toString);
    }

    @Autowired ContextBuilder contextBuilder;
    @Autowired KnowledgeBase knowledgeBase;
    @Autowired SaveStateStore saveRepo;
    @Autowired ActorStore actorRepo;
    @Autowired ActorReader actorReader;
    @Autowired ScenarioContentStore contentStore;
    @Autowired ArcStore arcStore;
        @Autowired KnowledgeService knowledgeService;
    @Autowired CharacterViewBuilder characterViewBuilder;
    @Autowired CharacterInputBuilder characterInputBuilder;
    @Autowired PlayerReadController playerReadController;
    @Autowired ApplicationContext applicationContext;
    @Autowired ObjectMapper om;
    @Autowired KnowledgeValidator knowledgeValidator;

    private SaveState save() {
        return saveRepo.find(TurnPipeline.SLOT).orElseThrow();
    }

    private List<Actor> partyActors(SaveState st) {
        List<?> ids = (List<?>) st.getData().get("party");
        return ids.stream().map(id -> actorRepo.findById(String.valueOf(id)).orElse(null))
                .filter(Objects::nonNull).toList();
    }

    @Test void teamBlockShowsPartyAndTempFollowersInBothLayers() throws Exception {
        SaveState st = save();
        List<Actor> party = partyActors(st);
        Actor local = party.stream().filter(a -> !ActorData.of(a).remote()).findFirst().orElseThrow();
        Actor remote = party.stream().filter(actor -> ActorData.of(actor).remote()).findFirst().orElseThrow();
        Actor tmp = Actor.builder().id("c_temp_test").name("TempFollower")
                .kind(com.wanxiang.engine.domain.shared.ActorKind.INDIVIDUAL).control(Control.AI)
                .templates(new java.util.ArrayList<>())
                .data(new java.util.HashMap<>(Map.of("transient", true))).build();
        actorRepo.save(tmp);
        Map<String, Object> pst = new LinkedHashMap<>();
        pst.put(local.getName(), Map.of("mode", "away", "where", "guarding the gate"));
        pst.put("TempFollower", Map.of("mode", "with", "where", "guiding"));
        st.getData().put("partyStatus", pst);

        String ctx = contextBuilder.build(st, "test input");
        assertTrue(ctx.contains("- " + local.getName() + "（" + local.getId() + "）："));
        assertTrue(ctx.contains("不在身边：guarding the gate"));
        assertTrue(ctx.contains("- " + remote.getName() + "（" + remote.getId() + "）："));
        assertTrue(ctx.contains("腕表在线（远程）"));
        assertTrue(ctx.contains("- TempFollower（c_temp_test）：临时同行者｜【随行】在你身边、同处当前场景：guiding"));

        String review = contextBuilder.buildReviewInput(st, "A short narration", om.readTree("[]"),
                om.readTree("{}"), "test input", om.readTree("[]"));
        assertTrue(review.contains("- " + local.getName() + "：不在身边：guarding the gate"));
        assertTrue(review.contains("- " + remote.getName() + "：腕表在线（远程）"));
        assertTrue(review.contains("- TempFollower（临时同行者）：随行（在场）：guiding"));
        String stateInput = contextBuilder.buildStateInput(st, "A short narration", "test input");
        assertTrue(stateInput.contains("【队伍随行状态】"), "记录员输入应包含队伍随行状态，才知道 party_status 能写谁");
        assertTrue(stateInput.contains("- " + local.getName() + "：不在身边：guarding the gate"));
        assertTrue(stateInput.contains("- " + remote.getName() + "：腕表在线（远程）"));
        assertTrue(stateInput.contains("- TempFollower（临时同行者）：随行（在场）：guiding"));
        actorRepo.delete(tmp);
    }

    @Test void transientTemplateCatalogIsListedAndInjectedIntoCharacterPrompt() throws Exception {
        SaveState st = save();
        String ctx = contextBuilder.build(st, "test input");
        assertTrue(ctx.contains("【路人模板"), "事实层输入应列出可用路人模板目录");
        assertTrue(ctx.contains("t_passerby_us"), "目录应包含多个路人模板 id");
        assertTrue(ctx.contains("t_passerby_gb"));
        assertTrue(ctx.contains("t_passerby："), "目录应包含默认本地路人模板");
        assertTrue(ctx.lines().anyMatch(l -> l.contains("- t_passerby：") && l.contains("默认")),
                "模板的 default 标记应在 JavaBean → Map 转换后保留");

        Actor tmp = Actor.builder().id("c_tpl_us_test").name("TemplateTester")
                .kind(com.wanxiang.engine.domain.shared.ActorKind.INDIVIDUAL).control(Control.AI)
                .templates(new java.util.ArrayList<>(List.of("t_passerby_us")))
                .data(new java.util.HashMap<>(Map.of("transient", true, "template", "t_passerby_us", "role", "美国商人")))
                .build();
        actorRepo.save(tmp);
        try {
            Map<String, Object> view = characterViewBuilder.buildView(st, tmp);
            assertTrue(view.get("templates") instanceof List<?>, "角色视图应加载绑定的模板");
            String input = characterInputBuilder.buildInput(st, tmp, view, "hello", om.readTree("[]"));
            assertTrue(input.contains("美国路人（1924）"));
            assertTrue(input.contains("时代常识"));
            assertTrue(input.contains("说话风格"));
            assertTrue(input.contains("美式英语口音"));
        } finally {
            actorRepo.delete(tmp);
        }
    }

    @Test void knowledgeBaseResolvesDocKeysAndCatalog() {
        SaveState st = save();
        assertNotNull(knowledgeBase.docContent("世界:world"));
        assertNotNull(knowledgeBase.docContent("世界:真相"));
        assertNotNull(knowledgeBase.docContent("地区:" + st.getLocationId()));

        String playerId = st.getPlayerId();
        String playerName = actorReader.find(playerId).map(ActorView::name).orElse(playerId);
        assertTrue(knowledgeBase.docContent("角色:" + playerId).contains(playerName));

        TextBlock persona = contentStore.findAllTextBlocks().stream()
                .filter(tb -> "persona".equals(tb.getField())).findFirst().orElseThrow();
        Actor personaActor = actorRepo.findById(persona.getOwnerId()).orElseThrow();
        assertTrue(knowledgeBase.docContent(personaActor.getId() + ":persona").contains(personaActor.getName()));

        TextBlock itemDoc = contentStore.findAllTextBlocks().stream()
                .filter(tb -> "lore".equals(tb.getField()) && tb.getOwnerId() != null && tb.getOwnerId().startsWith("i_"))
                .findFirst().orElseThrow();
        String itemKey = itemDoc.getOwnerId().substring(2);
        assertNotNull(knowledgeBase.docContent("物品:" + itemKey));
        assertNull(knowledgeBase.docContent("no_such_key_xyz"));

        String catalog = knowledgeBase.docCatalog();
        assertTrue(catalog.contains("- 世界:world"));
        assertTrue(catalog.contains("- 角色:" + playerId));
        assertTrue(catalog.contains("- 物品:" + itemKey));
    }

    @Test void narrativeInputMasksPartialAndHiddenIdentity() throws Exception {
        SaveState st = save();
        String playerId = st.getPlayerId();
        String playerName = actorReader.find(playerId).map(ActorView::name).orElse(playerId);
        String factJson = om.writeValueAsString(Map.of("facts", List.of(
                Map.of("actor", playerId, "name", playerName, "did", "FullDid", "visible", "full"),
                Map.of("actor", "c_partial_ref", "name", "HiddenFigure", "did", "SecretDid",
                        "result", "SecretResult", "visible", "partial", "player_sees", "A cloaked figure"),
                Map.of("actor", "c_hidden_only", "name", "HiddenOnly", "did", "HiddenDid",
                        "result", "HiddenResult", "visible", "hidden"))));
        String in = contextBuilder.buildNarrativeInput(st, om.readTree(factJson), "observe");
        assertTrue(in.contains(playerId));
        assertTrue(in.contains("FullDid"));
        assertTrue(in.contains("A cloaked figure"));
        assertTrue(in.contains("c_partial_ref"), "partial fact 应保留稳定 actorId 供叙事层保持同一人物引用");
        assertFalse(in.contains("SecretDid"));
        assertFalse(in.contains("SecretResult"));
        assertFalse(in.contains("HiddenFigure"));
        assertFalse(in.contains("HiddenOnly"));
        assertFalse(in.contains("c_hidden_only"));
        assertFalse(in.contains("HiddenDid"));
        assertFalse(in.contains("HiddenResult"));
    }

    @Test void narrativeInputUsesObserverDisplayNameForFullFacts() throws Exception {
        SaveState st = save();
        String playerId = st.getPlayerId();
        Actor disguised = Actor.builder().id("c_disguised_npc").name("True Identity Name")
                .kind(ActorKind.INDIVIDUAL).control(Control.AI)
                .data(new LinkedHashMap<>(Map.of("publicName", "Public Alias")))
                .build();
        actorRepo.save(disguised);
        try {
            String factJson = om.writeValueAsString(Map.of("facts", List.of(
                    Map.of("actor", "c_disguised_npc", "name", "True Identity Name", "did", "Observed",
                            "visible", "full", "perceived_by", List.of(playerId, "c_disguised_npc")))));
            String in = contextBuilder.buildNarrativeInput(st, om.readTree(factJson), "observe");
            assertTrue(in.contains("Public Alias"), "full fact 的称呼必须使用玩家视角显示名");
            assertFalse(in.contains("True Identity Name"), "未识破角色的真名不应进入叙事层事实清单");
        } finally {
            actorRepo.deleteById("c_disguised_npc");
        }
    }

    @Test void stateEndpointReturnsOnlyVisibleFields() {
        Map<String, Object> state = playerReadController.state();
        Map<?, ?> data = (Map<?, ?>) state.get("data");
        assertFalse(data.containsKey("lastFacts"));
        assertFalse(data.containsKey("initialBeliefs"));
        assertFalse(data.containsKey("threatProgress"));
        assertFalse(data.containsKey("anchors"));
        assertFalse(data.containsKey("summary"));
        assertTrue(data.containsKey("turnNo"));
        assertTrue(data.containsKey("inventory"));
        assertTrue(data.containsKey("nodeOrd"));
    }

    @Test void factsEndpointHidesUnknownActorsAndThreats() {
        SaveState st = save();
        java.util.Set<String> partyIds = new java.util.HashSet<>();
        if (st.getData().get("party") instanceof List<?> pl) for (Object id : pl) partyIds.add(String.valueOf(id));
        Map<String, Object> facts = playerReadController.facts();
        List<?> people = (List<?>) facts.get("people");
        assertFalse(people.isEmpty());
        for (Object po : people) {
            String name = String.valueOf(((Map<?, ?>) po).get("name"));
            Actor a = actorRepo.findByName(name).orElseThrow();
            Object knownObj = a.getData().get("known");
            boolean known = Boolean.TRUE.equals(knownObj) || "true".equalsIgnoreCase(String.valueOf(knownObj));
            Object transObj = a.getData().get("transient");
            boolean trans = Boolean.TRUE.equals(transObj) || "true".equalsIgnoreCase(String.valueOf(transObj));
            assertTrue(known || a.getControl() == Control.PLAYER || partyIds.contains(a.getId()) || trans,
                    "Unexpected unknown actor exposed: " + name);
        }
        List<?> threats = (List<?>) facts.get("threats");
        for (Object to : threats) {
            String name = String.valueOf(((Map<?, ?>) to).get("name"));
            Actor a = actorRepo.findByName(name).orElse(null);
            assertNotNull(a);
            Object knownObj = a.getData().get("known");
            assertTrue(Boolean.TRUE.equals(knownObj) || "true".equalsIgnoreCase(String.valueOf(knownObj)),
                    "Unexpected unknown threat exposed: " + name);
        }
    }

    @Test void debugControllerDisabledByDefault() {
        assertTrue(applicationContext.getBeansOfType(DebugController.class).isEmpty());
    }

    @Test void impressionsEndpointReturnsOnlyPlayerProjection() {
        SaveState st = save();
        Map<String, Object> out = playerReadController.impressions();
        assertEquals(st.getPlayerId(), out.get("observer"));
        Map<?, ?> imps = (Map<?, ?>) out.get("impressions");
        assertFalse(imps.isEmpty());
        assertTrue(imps.containsKey("c_6m3x9q2t"));
        // 玩家初始印象里没有未识破的隐藏角色，也不包含任何 secret 原文
        assertFalse(imps.containsKey("c_9x4r2tb7"));
        String json = imps.toString();
        assertFalse(json.contains("赤色复仇者"));
        assertFalse(json.contains("sec_"));
        assertTrue(json.contains("老搭档"));
    }

    @Test void memoriesEndpointOnlyAllowsPlayerActor() {
        SaveState st = save();
        assertDoesNotThrow(() -> playerReadController.memories(null));
        assertDoesNotThrow(() -> playerReadController.memories(st.getPlayerId()));
        Throwable t = assertThrows(RuntimeException.class, () -> playerReadController.memories("c_6m3x9q2t"));
        assertTrue(String.valueOf(t.getMessage()).contains("protagonist"));
    }

    @Test void metaEndpointProvidesScenarioInfoFromData() {
        Map<String, Object> meta = playerReadController.meta();
        assertFalse(String.valueOf(meta.get("name")).isBlank());
        assertTrue(((Number) meta.get("nodes")).intValue() > 0);
        assertFalse(((Map<?, ?>) meta.get("locations")).isEmpty());
        Map<?, ?> endings = (Map<?, ?>) meta.get("endings");
        assertFalse(endings.isEmpty());
        assertTrue(endings.values().stream().allMatch(v -> v != null && !String.valueOf(v).isBlank()));
    }

    @Test void metaEndpointExposesRegionParentsForPlayerBreadcrumb() {
        Actor parent = Actor.builder().id("r_meta_parent").name("Meta Province")
                .kind(com.wanxiang.engine.domain.shared.ActorKind.REGION).data(new java.util.HashMap<>()).build();
        Actor child = Actor.builder().id("r_meta_child").name("Meta District")
                .kind(com.wanxiang.engine.domain.shared.ActorKind.REGION)
                .data(new java.util.HashMap<>(Map.of("parentId", "r_meta_parent"))).build();
        actorRepo.saveAll(List.of(parent, child));
        try {
            Map<String, Object> meta = playerReadController.meta();
            Map<?, ?> locations = (Map<?, ?>) meta.get("locations");
            assertEquals("Meta District", locations.get("r_meta_child"));
            Map<?, ?> parents = (Map<?, ?>) meta.get("regionParents");
            assertNotNull(parents);
            assertEquals("r_meta_parent", parents.get("r_meta_child"));
        } finally {
            actorRepo.delete(child);
            actorRepo.delete(parent);
        }
    }

    @Test void contextsIncludeKnowledgeBoundariesAndActiveIntents() throws Exception {
        SaveState st = save();
        Actor holder = actorRepo.findAll().stream()
                .filter(a -> a.getKind() == com.wanxiang.engine.domain.shared.ActorKind.INDIVIDUAL)
                .filter(a -> a.getControl() != Control.PLAYER)
                .filter(a -> !knowledgeService.visibleBeliefs(a.getId()).isEmpty())
                .findFirst().orElseThrow();
        Belief belief = knowledgeService.visibleBeliefs(holder.getId()).get(0);

        Map<String, Object> intent = new LinkedHashMap<>();
        intent.put("owner", holder.getName());
        intent.put("goal", "Test goal");
        intent.put("steps", List.of("step1", "step2"));
        intent.put("step", 0);
        intent.put("status", "active");
        intent.put("minutesPerStep", 60);
        Map<String, Object> intents = new LinkedHashMap<>();
        intents.put("in_1", intent);
        st.getData().put("intents", intents);

        String ctx = contextBuilder.build(st, "test input");
        // 事实层 GM 不再拿到所有 NPC 的信念/知识汇总（防止替 NPC 全知说话）；意图仍注入
        assertFalse(ctx.contains("【角色知识"));
        assertFalse(ctx.contains(belief.getText()));
        assertTrue(ctx.contains("【进行中的意图/差事"));
        assertTrue(ctx.contains("Test goal"));

        String review = contextBuilder.buildReviewInput(st, "A short narration", om.readTree("[]"),
                om.readTree("{}"), "test input", om.readTree("[]"));
        assertTrue(review.contains("【角色知识"));
        assertTrue(review.contains(belief.getText()));
        assertTrue(review.contains("Test goal"));
    }

    @Test void llmContextsUseProtagonistNameWithoutMetaWords() throws Exception {
        SaveState st = save();
        String name = actorReader.find(st.getPlayerId()).map(ActorView::name).orElse(st.getPlayerId());
        String factsCtx = contextBuilder.build(st, "look around");
        String stateCtx = contextBuilder.buildStateInput(st, "A short narration.", "look around");
        String narrCtx = contextBuilder.buildNarrativeInput(st, om.readTree("{\"facts\":[]}"), "look around");
        String reviewCtx = contextBuilder.buildReviewInput(st, "A short narration", om.readTree("[]"),
                om.readTree("{}"), "look around", om.readTree("[]"));
        String knowledgeReviewCtx = contextBuilder.buildKnowledgeReviewInput(st, "A short narration", om.readTree("[]"),
                om.readTree("{}"), "look around", om.readTree("[]"));
        String narrativeReviewCtx = contextBuilder.buildNarrativeReviewInput(st, "A short narration", om.readTree("[]"),
                om.readTree("{}"), "look around", om.readTree("[]"));
        for (String ctx : List.of(factsCtx, stateCtx, narrCtx, reviewCtx, knowledgeReviewCtx, narrativeReviewCtx)) {
            assertFalse(ctx.contains("玩家"), "发给 LLM 的上下文不应出现“玩家”元提示");
            assertFalse(ctx.contains("主角"), "发给 LLM 的上下文应直接使用主角名字");
        }
        assertTrue(factsCtx.contains("【" + name + "的认知】"));
        assertTrue(factsCtx.contains("【" + name + "的行动】look around"));
        assertTrue(factsCtx.contains("【" + name + "的档案】"));
        assertTrue(factsCtx.contains("【" + name + "已知】"));
        assertTrue(stateCtx.contains("【" + name + "的行动】look around"));
        assertTrue(reviewCtx.contains("【" + name + "的行动】look around"));
        assertTrue(knowledgeReviewCtx.contains("【" + name + "的行动】look around"));
        assertTrue(narrativeReviewCtx.contains("【" + name + "的行动】look around"));
        assertTrue(narrCtx.contains("【" + name + "的认知】"));
        assertTrue(narrCtx.contains("【" + name + "的行动】look around"));
    }

    @Test void atomicReviewerContextsKeepOnlyTheirOwnResponsibility() throws Exception {
        SaveState st = save();
        String playerId = st.getPlayerId();
        String playerName = actorReader.find(playerId).map(ActorView::name).orElse(playerId);
        List<Actor> informed = actorRepo.findAll().stream()
                .filter(a -> a.getKind() == com.wanxiang.engine.domain.shared.ActorKind.INDIVIDUAL)
                .filter(a -> a.getControl() == Control.AI)
                .filter(a -> !knowledgeService.visibleBeliefs(a.getId()).isEmpty())
                .toList();
        assertTrue(informed.size() >= 2, "测试剧本需要至少两个带信念的 AI 角色");
        Actor involved = informed.get(0);
        Actor uninvolved = informed.get(1);
        String involvedBelief = knowledgeService.visibleBeliefs(involved.getId()).get(0).getText();
        String uninvolvedBelief = knowledgeService.visibleBeliefs(uninvolved.getId()).get(0).getText();
        assertNotEquals(involvedBelief, uninvolvedBelief);

        var facts = om.readTree("[{\"actor\":\"" + playerId + "\",\"name\":\"" + playerName
                + "\",\"did\":\"观察四周\",\"result\":\"一切如常\",\"visible\":\"full\",\"perceived_by\":[\""
                + playerId + "\",\"" + involved.getId() + "\"]}]");
        var options = om.readTree("[{\"kind\":\"push\",\"text\":\"继续\"}]");
        var deltas = om.readTree("{\"_agent_audit\":[{\"actor\":\"" + involved.getId() + "\",\"name\":\""
                + involved.getName() + "\",\"speech\":\"PUBLIC_LINE\",\"action\":\"PUBLIC_ACTION\","
                + "\"memoryNote\":\"INTERNAL_MEMORY_MARKER\",\"privateMessages\":[{\"text\":\"PRIVATE_MARKER\"}],"
                + "\"relations\":[{\"how\":\"RELATION_MARKER\"}]}],"
                + "\"memory_notes\":{\"" + involved.getName() + "\":{\"note\":\"MEMORY_NOTE_MARKER\"}},"
                + "\"belief_updates\":[{\"actor\":\"" + involved.getName() + "\",\"text\":\"BELIEF_MARKER\"}],"
                + "\"flags\":{\"review_context_flag\":true}}");
        String narration = involved.getName() + "看着" + playerName + "，没有说话。";

        String knowledgeInput = contextBuilder.buildKnowledgeReviewInput(
                st, narration, options, deltas, "观察四周", facts);
        assertTrue(knowledgeInput.contains("【角色 Agent 台词与动作"), "知识审校应看到角色台词区块");
        assertTrue(knowledgeInput.contains("PUBLIC_LINE"));
        assertTrue(knowledgeInput.contains("PUBLIC_ACTION"));
        assertFalse(knowledgeInput.contains("INTERNAL_MEMORY_MARKER"));
        assertFalse(knowledgeInput.contains("PRIVATE_MARKER"));
        assertFalse(knowledgeInput.contains("RELATION_MARKER"));
        assertFalse(knowledgeInput.contains("MEMORY_NOTE_MARKER"));
        assertFalse(knowledgeInput.contains("BELIEF_MARKER"));
        assertTrue(knowledgeInput.contains("【角色知识"), "知识审校应看到本回合相关角色知识");
        assertTrue(knowledgeInput.contains(involvedBelief));
        assertFalse(knowledgeInput.contains(uninvolvedBelief), "未参与本回合的角色知识不应注入知识审校");
        assertFalse(knowledgeInput.contains("【敌方动向"), "敌方动向属于叙事审校，不应进入知识审校");
        assertFalse(knowledgeInput.contains("【进行中的意图/差事"), "意图属于叙事审校，不应进入知识审校");

        String narrativeInput = contextBuilder.buildNarrativeReviewInput(
                st, narration, options, deltas, "观察四周", facts);
        assertTrue(narrativeInput.contains(narration));
        assertTrue(narrativeInput.contains("【事实层清单"));
        assertTrue(narrativeInput.contains("【队伍随行状态】"));
        assertFalse(narrativeInput.contains("_agent_audit"));
        assertFalse(narrativeInput.contains("PUBLIC_LINE"));
        assertFalse(narrativeInput.contains("PRIVATE_MARKER"));
        assertFalse(narrativeInput.contains("MEMORY_NOTE_MARKER"));
        assertFalse(narrativeInput.contains("BELIEF_MARKER"));
        assertFalse(narrativeInput.contains("perceived_by"), "感知元数据由知识审校小组负责");
        assertFalse(narrativeInput.contains("【角色知识"), "角色知识库不应进入叙事审校");
        assertFalse(narrativeInput.contains(uninvolvedBelief));
        assertTrue(narrativeInput.contains("review_context_flag"), "叙事状态 deltas 应保留");
    }

    @Test void factContextIncludesKeyFlagHints() throws Exception {
        SaveState st = save();
        String arcId = String.valueOf(st.getData().get("activeArc"));
        Arc arc = arcStore.findArcById(arcId).orElseThrow();
        String flagKey = null;
        if (arc.getData().get("endings") instanceof List<?> endings) {
            outer:
            for (Object eo : endings) {
                if (!(eo instanceof Map<?, ?> e) || !(e.get("rules") instanceof List<?> rules)) continue;
                for (Object ro : rules) {
                    if (ro instanceof Map<?, ?> r && r.get("flag") != null) {
                        flagKey = String.valueOf(r.get("flag"));
                        break outer;
                    }
                }
            }
        }
        assertNotNull(flagKey);
        String ctx = contextBuilder.build(st, "test input");
        assertTrue(ctx.contains("【关键 flag"));
        assertTrue(ctx.contains(flagKey));
    }

    @Test void eventReactionsLoadedFromScenario() {
        SaveState st = save();
        assertTrue(st.getData().get("eventReactions") instanceof List<?> list && !list.isEmpty());
    }

    @Test void freshImportPreservesWorldFactKeywords() {
        assertTrue(contentStore.findAllWorldFacts().stream()
                .anyMatch(f -> f.getLockedUntil() != null && f.getKeywords() != null && !f.getKeywords().isBlank()));
    }

    @Test void reviewInputUsesEffectiveDeltasForTeamAndNpcStatus() throws Exception {
        SaveState st = save();
        List<Actor> party = partyActors(st);
        Actor local = party.stream().filter(a -> !ActorData.of(a).remote()).findFirst().orElseThrow();
        java.util.Set<String> partyIds = new java.util.HashSet<>();
        for (Actor a : party) partyIds.add(a.getId());
        Actor target = actorRepo.findAll().stream()
                .filter(a -> a.getKind() == com.wanxiang.engine.domain.shared.ActorKind.INDIVIDUAL)
                .filter(a -> a.getControl() == Control.AI && !partyIds.contains(a.getId()))
                .findFirst().orElseThrow();

        String deltasJson = om.writeValueAsString(Map.of(
                "party_status", Map.of(local.getName(), Map.of("mode", "away", "where", "guarding the gate")),
                "npc_status", Map.of(target.getName(), "captured")));
        String review = contextBuilder.buildReviewInput(st, "A short narration", om.readTree("[]"),
                om.readTree(deltasJson), "test input", om.readTree("[]"));
        assertTrue(review.contains("- " + local.getName() + "：不在身边：guarding the gate"));
        assertFalse(review.contains("- " + local.getName() + "：随行（在场）"));
        assertTrue(review.lines().anyMatch(l -> l.startsWith("- " + target.getName() + "｜") && l.endsWith("｜captured")));
    }

    @Test void goalAndProposalAreInjectedIntoCharacterPrompt() throws Exception {
        SaveState st = save();
        Actor member = partyActors(st).stream().filter(a -> a.getControl() == Control.AI && !ActorData.of(a).remote())
                .findFirst().orElseThrow();
        Map<String, Object> goal = new LinkedHashMap<>();
        goal.put("id", "goal_test1");
        goal.put("ownerId", member.getId());
        goal.put("ownerName", member.getName());
        goal.put("text", "帮妈妈去邮局寄信");
        goal.put("steps", List.of("去邮局", "寄信"));
        goal.put("condition", "先拿到邮票");
        goal.put("status", "active");
        goal.put("priority", 60);
        Map<String, Object> goalsAll = new LinkedHashMap<>();
        goalsAll.put(member.getId(), new java.util.ArrayList<>(List.of(goal)));
        Map<String, Object> prop = new LinkedHashMap<>();
        prop.put("id", "prop_test1");
        prop.put("from", "妈妈");
        prop.put("fromId", "c_mom");
        prop.put("to", member.getName());
        prop.put("toId", member.getId());
        prop.put("topic", "转校");
        prop.put("argument", "市里学校更好");
        prop.put("suggestedGoal", "转学到市里");
        prop.put("suggestedSteps", List.of("准备材料"));
        prop.put("status", "pending");
        prop.put("createdTurn", 1);
        Actor playerActor = actorRepo.findById(st.getPlayerId()).orElseThrow();
        Map<String, Object> sent = new LinkedHashMap<>();
        sent.put("id", "prop_sent1");
        sent.put("from", member.getName());
        sent.put("fromId", member.getId());
        sent.put("to", playerActor.getName());
        sent.put("toId", playerActor.getId());
        sent.put("topic", "棚下对峙");
        sent.put("argument", "让开半步我就回答");
        sent.put("offer", "回答这一班次的消息");
        sent.put("suggestedGoal", "改用搭话盘问");
        sent.put("suggestedSteps", List.of("后撤半步", "直接询问"));
        sent.put("status", "conditional");
        sent.put("decision", "conditional");
        sent.put("condition", "先让开棚沿那侧");
        sent.put("reason", "不想被堵住退路");
        sent.put("createdTurn", 1);
        sent.put("updatedTurn", 2);
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("prop_test1", prop);
        props.put("prop_sent1", sent);
        Object oldGoals = st.getData().get("actorGoals");
        Object oldProps = st.getData().get("pendingProposals");
        try {
            st.getData().put("actorGoals", goalsAll);
            st.getData().put("pendingProposals", props);
            Map<String, Object> view = characterViewBuilder.buildView(st, member);
            assertTrue(view.get("goals") instanceof List<?> gl && !gl.isEmpty());
            assertTrue(view.get("pendingProposals") instanceof List<?> pl && pl.size() == 1);
            String input = characterInputBuilder.buildInput(st, member, view, "test", om.readTree("[]"));
            assertTrue(input.contains("你当前的近期目标"), input);
            assertTrue(input.contains("帮妈妈去邮局寄信"));
            assertTrue(input.contains("待你回应的提议"));
            assertTrue(input.contains("prop_test1"));
            assertTrue(input.contains("转校"));
            assertTrue(input.contains("市里学校更好"));
            assertEquals(1, ((List<?>) view.get("sentProposals")).size());
            assertTrue(input.contains("你已提出的提议与承诺"), input);
            assertTrue(input.contains("proposal_sent") || input.contains("prop_sent1"));
            assertTrue(input.contains("回答这一班次的消息"));
            assertTrue(input.contains("有条件接受"));
            assertTrue(input.contains("先让开棚沿那侧"));
            assertTrue(input.contains("不想被堵住退路"));
            assertFalse(input.contains("玩家"));
            assertFalse(input.contains("主角"));
        } finally {
            if (oldGoals == null) st.getData().remove("actorGoals"); else st.getData().put("actorGoals", oldGoals);
            if (oldProps == null) st.getData().remove("pendingProposals"); else st.getData().put("pendingProposals", oldProps);
        }
    }

    @Test void privateMessagesAppearInRecipientAndSenderPrompts() throws Exception {
        SaveState st = save();
        Actor member = partyActors(st).stream().filter(a -> a.getControl() == Control.AI && !ActorData.of(a).remote())
                .findFirst().orElseThrow();
        Actor playerActor = actorRepo.findById(st.getPlayerId()).orElseThrow();
        Map<String, Object> incoming = new LinkedHashMap<>();
        incoming.put("id", "pmsg_in1");
        incoming.put("channelId", "dm:" + playerActor.getId() + "|" + member.getId());
        incoming.put("fromId", playerActor.getId());
        incoming.put("fromName", playerActor.getName());
        incoming.put("toId", member.getId());
        incoming.put("toName", member.getName());
        incoming.put("text", "私下问你一件事：今晚别走正门");
        incoming.put("purpose", "question");
        incoming.put("expectsReply", true);
        incoming.put("turn", 1);
        incoming.put("status", "pending");
        incoming.put("playerChannel", true);
        Map<String, Object> outgoing = new LinkedHashMap<>();
        outgoing.put("id", "pmsg_out1");
        outgoing.put("channelId", "dm:" + playerActor.getId() + "|" + member.getId());
        outgoing.put("fromId", member.getId());
        outgoing.put("fromName", member.getName());
        outgoing.put("toId", playerActor.getId());
        outgoing.put("toName", playerActor.getName());
        outgoing.put("text", "我昨天私下提醒过你带钥匙");
        outgoing.put("purpose", "info");
        outgoing.put("expectsReply", true);
        outgoing.put("turn", 1);
        outgoing.put("status", "replied");
        outgoing.put("playerChannel", true);
        Object oldMsgs = st.getData().get(PrivateMessageService.KEY);
        try {
            st.getData().put(PrivateMessageService.KEY, new java.util.ArrayList<>(List.of(incoming, outgoing)));
            Map<String, Object> view = characterViewBuilder.buildView(st, member);
            assertEquals(1, ((List<?>) view.get("privateMessages")).size());
            assertEquals(1, ((List<?>) view.get("sentPrivateMessages")).size());
            String input = characterInputBuilder.buildInput(st, member, view, "test", om.readTree("[]"));
            assertTrue(input.contains("私聊消息（仅你可见"), input);
            assertTrue(input.contains("今晚别走正门"), input);
            assertTrue(input.contains("你最近发出的私聊"), input);
            assertTrue(input.contains("我昨天私下提醒过你带钥匙"), input);
            assertTrue(input.contains("已回复"), input);
            assertFalse(input.contains("玩家"));
            assertFalse(input.contains("主角"));
        } finally {
            if (oldMsgs == null) st.getData().remove(PrivateMessageService.KEY);
            else st.getData().put(PrivateMessageService.KEY, oldMsgs);
        }
    }

    @Test void proposalNamesAndTextAreSanitizedForObserverWhoDoesNotKnowTrueName() throws Exception {
        SaveState st = save();
        Actor observer = actorRepo.findById("c_9x4r2tb7").orElseThrow();
        Actor player = actorRepo.findById(st.getPlayerId()).orElseThrow();
        String playerTrueName = "沈砚";
        Map<String, Object> incoming = new LinkedHashMap<>();
        incoming.put("id", "prop_leak_in");
        incoming.put("fromId", player.getId());
        incoming.put("from", playerTrueName);
        incoming.put("toId", observer.getId());
        incoming.put("to", observer.getName());
        incoming.put("topic", playerTrueName + "建议配合");
        incoming.put("argument", "我是" + playerTrueName + "，配合可以减刑");
        incoming.put("offer", "让" + playerTrueName + "帮你作证");
        incoming.put("suggestedGoal", "听" + playerTrueName + "的安排");
        incoming.put("suggestedSteps", List.of("跟" + playerTrueName + "走"));
        incoming.put("status", "pending");
        Map<String, Object> outgoing = new LinkedHashMap<>();
        outgoing.put("id", "prop_leak_out");
        outgoing.put("fromId", observer.getId());
        outgoing.put("toId", player.getId());
        outgoing.put("to", playerTrueName);
        outgoing.put("topic", "别让" + playerTrueName + "动手");
        outgoing.put("offer", "我向" + playerTrueName + "承诺先谈");
        outgoing.put("status", "conditional");
        outgoing.put("condition", "让" + playerTrueName + "先松手");
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("prop_leak_in", incoming);
        props.put("prop_leak_out", outgoing);
        Object oldProps = st.getData().get("pendingProposals");
        try {
            st.getData().put("pendingProposals", props);
            Map<String, Object> view = characterViewBuilder.buildView(st, observer);
            String input = characterInputBuilder.buildInput(st, observer, view, "test", om.readTree("[]"));
            assertTrue(input.contains("prop_leak_in"));
            assertTrue(input.contains("prop_leak_out"));
            assertFalse(input.contains(playerTrueName), "未识破身份时提议里的真名应替换为观察者称呼/公开名");
            assertTrue(knowledgeValidator.checkPromptLeak(st, observer, input, java.util.Set.of()).isEmpty(),
                    "提议格式化后不应触发角色 Agent 生成前硬拦截");
        } finally {
            if (oldProps == null) st.getData().remove("pendingProposals");
            else st.getData().put("pendingProposals", oldProps);
        }
    }

    @Test void privateMessagesAreSanitizedForObserverWhoDoesNotKnowTrueName() throws Exception {
        SaveState st = save();
        Actor observer = actorRepo.findById("c_9x4r2tb7").orElseThrow();
        Actor player = actorRepo.findById(st.getPlayerId()).orElseThrow();
        String playerTrueName = "沈砚";
        Map<String, Object> incoming = new LinkedHashMap<>();
        incoming.put("id", "pmsg_leak_in");
        incoming.put("fromId", player.getId());
        incoming.put("fromName", playerTrueName);
        incoming.put("toId", observer.getId());
        incoming.put("toName", observer.getName());
        incoming.put("text", playerTrueName + "私下告诉你一个秘密");
        incoming.put("purpose", "info");
        incoming.put("turn", 1);
        incoming.put("status", "pending");
        incoming.put("expectsReply", true);
        Map<String, Object> outgoing = new LinkedHashMap<>();
        outgoing.put("id", "pmsg_leak_out");
        outgoing.put("fromId", observer.getId());
        outgoing.put("fromName", observer.getName());
        outgoing.put("toId", player.getId());
        outgoing.put("toName", playerTrueName);
        outgoing.put("text", "我提醒" + playerTrueName + "小心");
        outgoing.put("purpose", "info");
        outgoing.put("turn", 1);
        outgoing.put("status", "pending");
        Object oldMsgs = st.getData().get(PrivateMessageService.KEY);
        try {
            st.getData().put(PrivateMessageService.KEY, new java.util.ArrayList<>(List.of(incoming, outgoing)));
            Map<String, Object> view = characterViewBuilder.buildView(st, observer);
            String input = characterInputBuilder.buildInput(st, observer, view, "test", om.readTree("[]"));
            assertTrue(input.contains("pmsg_leak_in"));
            assertTrue(input.contains("pmsg_leak_out"));
            assertFalse(input.contains(playerTrueName), "未识破身份时私聊里的真名应替换为观察者称呼/公开名");
            assertTrue(knowledgeValidator.checkPromptLeak(st, observer, input, java.util.Set.of()).isEmpty(),
                    "私聊格式化后不应触发角色 Agent 生成前硬拦截");
        } finally {
            if (oldMsgs == null) st.getData().remove(PrivateMessageService.KEY);
            else st.getData().put(PrivateMessageService.KEY, oldMsgs);
        }
    }

    @Test void compactViewDropsOldHistoryWhileKeepingCurrentEssentials() {
        Map<String, Object> view = new LinkedHashMap<>();
        List<Map<String, Object>> sent = new ArrayList<>();
        sent.add(new LinkedHashMap<>(Map.of("id", "pending1", "status", "pending")));
        sent.add(new LinkedHashMap<>(Map.of("id", "resolved1", "status", "accepted")));
        sent.add(new LinkedHashMap<>(Map.of("id", "resolved2", "status", "rejected")));
        sent.add(new LinkedHashMap<>(Map.of("id", "resolved3", "status", "expired")));
        view.put("sentProposals", sent);
        view.put("pendingProposals", List.of(Map.of("id", "incoming")));
        view.put("sentPrivateMessages", List.of("a", "b", "c"));
        view.put("recentRelations", List.of("a", "b", "c", "d"));
        view.put("recentEvents", List.of("e1", "e2", "e3", "e4"));
        view.put("memories", List.of("m1", "m2", "m3"));
        view.put("subjectMemories", List.of("sm1", "sm2", "sm3", "sm4"));
        view.put("knownOtherSecrets", List.of("s1", "s2", "s3"));
        view.put("impressions", new LinkedHashMap<>(Map.of("on1", Map.of("x", 1), "off1", Map.of("x", 2))));
        view.put("onSceneIds", List.of("on1"));
        Map<String, Object> compact = characterViewBuilder.compactView(view);
        assertEquals(1, ((List<?>) compact.get("sentProposals")).size());
        assertEquals("pending1", ((Map<?, ?>) ((List<?>) compact.get("sentProposals")).get(0)).get("id"));
        assertEquals(1, ((List<?>) compact.get("pendingProposals")).size());
        assertEquals(2, ((List<?>) compact.get("sentPrivateMessages")).size());
        assertEquals(1, ((List<?>) compact.get("recentRelations")).size());
        assertEquals(2, ((List<?>) compact.get("recentEvents")).size());
        assertEquals(2, ((List<?>) compact.get("memories")).size());
        assertEquals(2, ((List<?>) compact.get("subjectMemories")).size(), "专项记忆也必须随 compactView 一起裁剪");
        assertEquals(2, ((List<?>) compact.get("knownOtherSecrets")).size());
        assertEquals(1, ((Map<?, ?>) compact.get("impressions")).size());
        assertTrue(((Map<?, ?>) compact.get("impressions")).containsKey("on1"));
    }
}
