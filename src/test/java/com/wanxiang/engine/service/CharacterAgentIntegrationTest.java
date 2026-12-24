package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.character.CharacterAgentService;
import com.wanxiang.engine.service.character.CharacterInputBuilder;
import com.wanxiang.engine.service.character.CharacterViewBuilder;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.knowledge.KnowledgeValidator;
import com.wanxiang.engine.service.scenario.ScenarioArchiveService;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import com.wanxiang.engine.service.secret.SecretExposureService;
import com.wanxiang.engine.service.secret.SecretKnowledgeService;
import com.wanxiang.engine.service.turn.TurnPipeline;
import com.wanxiang.engine.support.ScriptedLlm;
import com.wanxiang.engine.support.TestLlmConfig;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.ActorData;
import com.wanxiang.engine.service.state.SaveStateData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:wanxiang_agent_test;DB_CLOSE_DELAY=-1;NON_KEYWORDS=DAY,HOUR,MINUTE",
        "spring.jpa.hibernate.ddl-auto=validate",
        "wanxiang.llm.mock=true",
        "wanxiang.agent.enabled=true"
})
@Import(TestLlmConfig.class)
class CharacterAgentIntegrationTest {

    private static Path runtimeTemp;

    @DynamicPropertySource
    static void runtimeDirs(DynamicPropertyRegistry registry) throws Exception {
        runtimeTemp = Files.createTempDirectory("wanxiang-runtime-agent-");
        registry.add("wanxiang.runtime-dir", () -> runtimeTemp.resolve("runtime").toString());
    }

    private static Path scenarioTemp;

    @DynamicPropertySource
    static void scenarioDir(DynamicPropertyRegistry registry) throws Exception {
        scenarioTemp = Files.createTempDirectory("wanxiang-scenario-agent-");
        copyTree(Paths.get("scenarios/timecop_1924"), scenarioTemp);
        registry.add("wanxiang.scenario-dir", () -> scenarioTemp.toString());
    }

    private static void copyTree(Path src, Path dst) throws Exception {
        try (Stream<Path> walk = Files.walk(src)) {
            for (Path p : walk.toList()) {
                Path target = dst.resolve(src.relativize(p));
                if (Files.isDirectory(p)) Files.createDirectories(target);
                else {
                    Files.createDirectories(target.getParent());
                    Files.copy(p, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    @Autowired TurnPipeline pipeline;
    @Autowired ScriptedLlm scriptedLlm;
    @Autowired SaveStateStore saveRepo;
    @Autowired ActorStore actorRepo;
    @Autowired ActorReader actorReader;
    @Autowired KnowledgeService knowledgeService;
    @Autowired SecretKnowledgeService secretKnowledgeService;
    @Autowired KnowledgeValidator knowledgeValidator;
    @Autowired CharacterViewBuilder viewBuilder;
    @Autowired CharacterInputBuilder characterInputBuilder;
    @Autowired CharacterAgentService agentService;
    @Autowired SecretExposureService secretExposureService;
    @Autowired ScenarioArchiveService scenarioArchiveService;
    @Autowired ScenarioRuntimePaths runtimePaths;
    @Autowired ObjectMapper om;
    String secretsDir;
    String auditDir;

    private String playerId;
    private String playerName;
    private Actor playerActor;
    private Actor localAlly;
    private Actor contactActor;
    private Actor hiddenActor;

    @BeforeEach
    void setUp() {
        scriptedLlm.reset();
        pipeline.reset();
        secretsDir = runtimePaths.secretsDir().toString();
        auditDir = runtimePaths.auditDir().toString();
        SaveState st = saveRepo.find(TurnPipeline.SLOT).orElseThrow();
        playerId = st.getPlayerId();
        playerName = actorReader.find(playerId).map(ActorView::name).orElse(playerId);
        playerActor = actorRepo.findById(playerId).orElseThrow();
        localAlly = findLocalAlly(st);
        hiddenActor = findHiddenActor(st);
        contactActor = findContactActor(st, hiddenActor);
    }

    private SaveState save() {
        return saveRepo.find(TurnPipeline.SLOT).orElseThrow();
    }

    private Map<String, Object> playerSecret() {
        return knowledgeService.secretsOf(playerActor).get(0);
    }

    private String firstKeyword(Map<String, Object> secret) {
        return KnowledgeValidator.keywordsOf(secret).get(0);
    }

    private String obfuscateWithZeroWidth(String text) {
        StringBuilder sb = new StringBuilder();
        text.codePoints().forEach(cp -> {
            if (sb.length() > 0) sb.append('\u200B');
            sb.appendCodePoint(cp);
        });
        return sb.toString();
    }

    private Set<String> partyIds(SaveState st) {
        Set<String> ids = new LinkedHashSet<>();
        if (st.getData().get("party") instanceof List<?> pl) for (Object o : pl) ids.add(String.valueOf(o));
        return ids;
    }

    private Actor findLocalAlly(SaveState st) {
        Set<String> party = partyIds(st);
        String psid = String.valueOf(playerSecret().get("id"));
        for (String id : party) {
            Actor a = actorRepo.findById(id).orElse(null);
            if (a == null || a.getControl() != Control.AI || viewBuilder.isRemoteActor(a)) continue;
            if (knowledgeService.authorizedSecretIds(a.getId(), st).contains(psid)) return a;
        }
        throw new IllegalStateException("缺少随行且知道主角秘密的队友");
    }

    private Actor findHiddenActor(SaveState st) {
        return actorRepo.findAll().stream()
                .filter(a -> a.getKind() == ActorKind.INDIVIDUAL && a.getControl() == Control.AI)
                .filter(a -> !viewBuilder.isRemoteActor(a))
                .filter(a -> !knowledgeService.secretsOf(a).isEmpty())
                .filter(a -> !knowledgeService.knownToPlayer(a, st))
                .filter(a -> !a.getName().equals(String.valueOf(knowledgeService.publicInfo(a).get("publicName"))))
                .findFirst().orElseThrow();
    }

    private Actor findContactActor(SaveState st, Actor hidden) {
        Set<String> party = partyIds(st);
        String psid = String.valueOf(playerSecret().get("id"));
        String hsid = String.valueOf(knowledgeService.secretsOf(hidden).get(0).get("id"));
        for (Actor a : actorRepo.findAll()) {
            if (a.getKind() != ActorKind.INDIVIDUAL || a.getControl() != Control.AI) continue;
            if (party.contains(a.getId()) || viewBuilder.isRemoteActor(a)) continue;
            if (!knowledgeService.knownToPlayer(a, st)) continue;
            List<Map<String, Object>> own = knowledgeService.secretsOf(a);
            if (own.isEmpty()) continue;
            Set<String> auth = knowledgeService.authorizedSecretIds(a.getId(), st);
            if (auth.contains(psid) || auth.contains(hsid)) continue;
            if (auth.contains(String.valueOf(own.get(0).get("id")))) return a;
        }
        throw new IllegalStateException("缺少合适的非队伍接触角色");
    }

    private String factsResponse(List<Map<String, Object>> facts, List<String> agents, Map<String, Object> deltas) throws Exception {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("facts", facts);
        if (agents != null) root.put("character_agents", agents);
        root.put("deltas", deltas == null ? Map.of("time", "+10m") : deltas);
        return om.writeValueAsString(root);
    }

    private Map<String, Object> playerFact(String did, String result) {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("actor", playerId);
        f.put("name", playerName);
        f.put("did", did);
        f.put("result", result);
        f.put("visible", "full");
        return f;
    }

    private Map<String, Object> actorFact(Actor a, String did, String result) {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("actor", a.getId());
        f.put("name", a.getName());
        f.put("did", did);
        f.put("result", result);
        f.put("visible", "full");
        return f;
    }

    private Map<String, Object> withPerceived(Map<String, Object> fact, String... actorIds) {
        fact.put("perceived_by", List.of(actorIds));
        return fact;
    }

    private String narrativeResponse(String narration) throws Exception {
        return om.writeValueAsString(Map.of("narration", narration, "options", List.of(
                Map.of("kind", "push", "text", "Push forward"),
                Map.of("kind", "investigate", "text", "Observe carefully"),
                Map.of("kind", "talk", "text", "Talk to someone"),
                Map.of("kind", "risk", "text", "Take a risk"))));
    }

    private void assertNoUnauthorizedSecretLeaks(String text, Actor observer, SaveState st) {
        Set<String> auth = knowledgeService.authorizedSecretIds(observer.getId(), st);
        for (Map<String, Object> sec : knowledgeService.allSecretDescriptors()) {
            String sid = String.valueOf(sec.get("id"));
            if (observer.getId().equals(String.valueOf(sec.get("ownerId"))) || auth.contains(sid)) continue;
            for (String kw : KnowledgeValidator.keywordsOf(sec)) {
                if (kw.length() >= 2) assertFalse(text.contains(kw), "上下文不应包含未授权秘密关键词：" + kw);
            }
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void characterAgentUsesScopedViewAndRecordsSupportedReconciliation() throws Exception {
        // 先制造一次“之前起过争执”的主观认知（仅内存），本回合再和解，验证“怎么和好的”被保留
        knowledgeService.appendRelation(localAlly, new LinkedHashMap<>(Map.of(
                "subject", playerId, "topic", "conflict", "from", "trusted", "to", "wary",
                "how", "此前搭档擅自离队，" + localAlly.getName() + "很生气", "source", "seed", "keyEvent", true)), 0);

        Map<String, Object> privateNote = withPerceived(
                playerFact("PRIVATE_PLAYER_NOTE 心里盘算", "PRIVATE_PLAYER_DEDUCTION"), playerId);
        List<Map<String, Object>> facts = List.of(
                withPerceived(playerFact("承认擅自离队，并把盯车路线交给" + localAlly.getName(),
                        localAlly.getName() + "盯着我，脸色不太好看"), playerId, localAlly.getId()),
                withPerceived(actorFact(localAlly, "在报摊对面盯着那辆黑色轿车", "等待搭档表态"), playerId, localAlly.getId()),
                privateNote);
        Map<String, Object> deltas = new LinkedHashMap<>();
        deltas.put("time", "+10m");
        deltas.put("newEvents", List.of(Map.of(
                "summary", "搭档向" + localAlly.getName() + "承认擅自离队，并把盯车路线交给" + localAlly.getName() + "，两人重新分工盯车",
                "witnessed_by", List.of(playerId, localAlly.getId()))));

        Map<String, Object> relationOk = new LinkedHashMap<>();
        relationOk.put("subject", playerId);
        relationOk.put("topic", "reconcile");
        relationOk.put("from", "wary");
        relationOk.put("to", "trusted");
        relationOk.put("how", "搭档承认擅自离队，并把盯车路线交给我，我们重新分工");
        relationOk.put("confidence", "known");
        relationOk.put("importance", 0.9);
        relationOk.put("keyEvent", true);
        Map<String, Object> relationFake = new LinkedHashMap<>();
        relationFake.put("subject", playerId);
        relationFake.put("topic", "conflict");
        relationFake.put("how", "完全无关的凭空编造内容");
        Map<String, Object> agentOut = new LinkedHashMap<>();
        agentOut.put("actor", localAlly.getId());
        agentOut.put("speech", "行，这次按你说的分头来，我盯后街的车。");
        agentOut.put("action", "收起左轮，回到报摊对面盯车");
        agentOut.put("emotion", "勉强信任");
        agentOut.put("memoryNote", "搭档承认擅自离队并把盯车路线交给我，我们重新分工。");
        agentOut.put("agendaAdvance", true);
        agentOut.put("relations", List.of(relationOk, relationFake));

        scriptedLlm.enqueue(
                factsResponse(facts, List.of(localAlly.getId()), deltas),
                om.writeValueAsString(agentOut),
                narrativeResponse("搭档收起左轮：“行，这次按你说的分头来。”"),
                "{\"time\":\"+10m\"}",
                "{\"pass\":true}");

        Map<String, Object> result = pipeline.run(localAlly.getName() + "，刚才是我擅自离队，接下来按你说的分头盯车。");

        assertEquals(6, scriptedLlm.calls());
        assertTrue(scriptedLlm.transactionFlags().stream().noneMatch(Boolean::booleanValue),
                "Character Agent LLM calls must run outside database transactions");

        // 角色 Agent 只看到自己的切片：有授权秘密与当前印象，没有未授权秘密
        String agentPrompt = scriptedLlm.prompts().get(1);
        assertTrue(agentPrompt.contains("你是本次跑团中的角色 Agent"));
        assertTrue(agentPrompt.contains(playerName));
        assertTrue(agentPrompt.contains("当前印象"));
        assertTrue(agentPrompt.contains("【本回合" + playerName + "的行动】"));
        assertTrue(agentPrompt.contains("【你自己的主线"));
        assertTrue(agentPrompt.contains("下一步打算"));
        assertTrue(agentPrompt.contains(String.valueOf(playerSecret().get("id"))));
        List<String> sentPrompts = scriptedLlm.prompts();
        for (int i = 0; i < sentPrompts.size(); i++) {
            String sent = sentPrompts.get(i);
            assertFalse(sent.contains("玩家"), "prompt#" + i + " 不应出现“玩家”元提示");
            int zi = sent.indexOf("主角");
            assertFalse(zi >= 0, "prompt#" + i + " 应直接使用主角名字；上下文：" + (zi >= 0 ? sent.substring(Math.max(0, zi - 80), Math.min(sent.length(), zi + 80)) : ""));
            assertFalse(sent.contains("{{protagonist}}"), "prompt#" + i + " 占位符应被替换");
        }
        assertTrue(agentPrompt.contains("承认擅自离队"), "perceived_by 包含该角色的 fact 应进入 Agent 视野");
        assertFalse(agentPrompt.contains("PRIVATE_PLAYER_NOTE"), "只给玩家看的私人 fact 不应进入 NPC Agent 上下文");
        assertFalse(agentPrompt.contains("PRIVATE_PLAYER_DEDUCTION"));
        assertNoUnauthorizedSecretLeaks(agentPrompt, localAlly, save());

        // Agent 台词合并进 facts，进入公开响应与叙事输入
        List<Map<String, Object>> outFacts = (List<Map<String, Object>>) result.get("facts");
        assertEquals(4, outFacts.size());
        assertTrue(outFacts.stream().anyMatch(f -> localAlly.getId().equals(f.get("actor"))
                && String.valueOf(f.get("result")).contains("按你说的分头来")));
        Map<String, Object> agentFact = outFacts.stream()
                .filter(f -> localAlly.getId().equals(f.get("actor"))
                        && String.valueOf(f.get("result")).contains("按你说的分头来"))
                .findFirst().orElseThrow();
        assertFalse(agentFact.containsKey("perceived_by"), "公开响应不应包含感知者元数据");
        SaveState savedAfterTurn = save();
        List<Map<String, Object>> savedFacts = (List<Map<String, Object>>) savedAfterTurn.getData().get("lastFacts");
        Map<String, Object> savedAgentFact = savedFacts.stream()
                .filter(f -> localAlly.getId().equals(f.get("actor")) && String.valueOf(f.get("result")).contains("按你说的分头来"))
                .findFirst().orElseThrow();
        assertTrue(((List<?>) savedAgentFact.get("perceived_by")).contains(localAlly.getId()));
        assertTrue(((List<?>) savedAgentFact.get("perceived_by")).contains(playerId));
        assertTrue(scriptedLlm.prompts().get(2).contains("按你说的分头来"));

        // 认知日志：只追加有证据的和解，编造的 conflict 被拦截；带 sourceEventId 与 turn
        List<String> eventIds = (List<String>) result.get("events");
        assertEquals(1, eventIds.size());
        String eventId = eventIds.get(0);
        Actor allyAfter = actorRepo.findById(localAlly.getId()).orElseThrow();
        List<Map<String, Object>> rels = (List<Map<String, Object>>) allyAfter.getData().get("relations");
        assertTrue(rels.stream().noneMatch(r -> String.valueOf(r.get("how")).contains("凭空编造")));
        Map<String, Object> latest = rels.get(rels.size() - 1);
        assertEquals("reconcile", latest.get("topic"));
        assertEquals("trusted", latest.get("to"));
        assertEquals(eventId, latest.get("sourceEventId"));
        assertEquals(1, latest.get("turn"));
        assertEquals(true, latest.get("keyEvent"));
        Map<?, ?> agendaProgress = (Map<?, ?>) save().getData().get("agendaProgress");
        assertTrue(agendaProgress.get(localAlly.getId()) instanceof Map<?, ?>, "在场 Agent 标记 agendaAdvance 时应推进自己的主线");
        assertEquals(1, ((Number) ((Map<?, ?>) agendaProgress.get(localAlly.getId())).get("step")).intValue());

        // 当前印象投影：态度已更新，并保留“怎么和好的”关键事件
        Map<String, Object> imp = knowledgeService.impressionFor(localAlly.getId(), playerId);
        assertEquals("trusted", imp.get("attitude"));
        assertEquals("reconcile", imp.get("lastTopic"));
        assertEquals(eventId, imp.get("lastEventId"));
        List<Map<String, Object>> keys = (List<Map<String, Object>>) imp.get("keyEvents");
        assertTrue(keys.stream().anyMatch(k -> "conflict".equals(k.get("type"))));
        assertTrue(keys.stream().anyMatch(k -> "reconcile".equals(k.get("type"))
                && String.valueOf(k.get("how")).contains("承认擅自离队")));
    }

    @Test
    void characterAgentSecretLeakIsBlockedBeforeFactsAndNarration() throws Exception {
        Map<String, Object> hiddenSecret = knowledgeService.secretsOf(hiddenActor).get(0);
        StringBuilder beliefs = new StringBuilder();
        for (var b : knowledgeService.visibleBeliefs(playerId)) beliefs.append(b.getText()).append(' ');
        String leakKw = KnowledgeValidator.keywordsOf(hiddenSecret).stream()
                .filter(k -> !beliefs.toString().contains(k)).findFirst()
                .orElseGet(() -> firstKeyword(hiddenSecret));
        String marker = "泄密标记ZZ";
        String leakSpeech = marker + "：那人是" + hiddenActor.getName() + "，" + leakKw + "的成员。";
        Map<String, Object> agentOut = new LinkedHashMap<>();
        agentOut.put("actor", localAlly.getId());
        agentOut.put("speech", leakSpeech);
        agentOut.put("action", "压低声音");
        agentOut.put("relations", List.of());
        int relationsBefore = knowledgeService.relationsOf(localAlly.getId()).size();

        scriptedLlm.enqueue(
                factsResponse(List.of(playerFact("询问" + localAlly.getName() + "对那个可疑人物的看法", localAlly.getName() + "沉默片刻")),
                        List.of(localAlly.getId()), Map.of("time", "+10m")),
                om.writeValueAsString(agentOut),
                narrativeResponse("搭档沉默片刻，没有多说什么。"),
                "{\"time\":\"+10m\"}",
                "{\"pass\":true}");

        Map<String, Object> result = pipeline.run(localAlly.getName() + "，你怎么看那个可疑的人？");

        assertEquals(6, scriptedLlm.calls());
        // 泄密台词被硬拦截：不进入事实清单、不进入公开响应、不进入叙事层上下文
        List<?> facts = (List<?>) result.get("facts");
        assertEquals(1, facts.size());
        String resultText = String.valueOf(result);
        assertFalse(resultText.contains(marker));
        assertFalse(resultText.contains(leakKw));
        assertFalse(resultText.contains(hiddenActor.getName()));
        String narrativePrompt = scriptedLlm.prompts().get(2);
        assertFalse(narrativePrompt.contains(marker));
        assertFalse(narrativePrompt.contains(leakKw));
        assertEquals(relationsBefore, knowledgeService.relationsOf(localAlly.getId()).size());
    }

    @Test
    @SuppressWarnings("unchecked")
    void characterAgentCanLearnSecretRevealedThisTurnAndResetRestoresSeedState() throws Exception {
        Map<String, Object> pSecret = playerSecret();
        String secretId = String.valueOf(pSecret.get("id"));
        String keyword = firstKeyword(pSecret);
        Map<String, Object> initialImp = knowledgeService.impressionFor(contactActor.getId(), playerId);
        String initialKnownAs = String.valueOf(initialImp.get("knownAs"));
        String newKnownAs = initialKnownAs + "，" + keyword;
        int initialRelationCount = knowledgeService.relationsOf(contactActor.getId()).size();
        assertFalse(knowledgeService.knowsSecret(contactActor.getId(), secretId, save()));

        String input = "我告诉" + contactActor.getName() + "，我是" + keyword + "，需要他帮忙盯住站前。";
        Map<String, Object> fact = withPerceived(playerFact("向" + contactActor.getName() + "表明自己是" + keyword,
                contactActor.getName() + "愣了一下，随即堆起笑"), playerId, contactActor.getId());
        Map<String, Object> deltas = new LinkedHashMap<>();
        deltas.put("time", "+10m");
        deltas.put("newEvents", List.of(Map.of(
                "summary", "搭档向" + contactActor.getName() + "表明自己是" + keyword + "，请他帮忙盯住站前",
                "witnessed_by", List.of(playerId, contactActor.getId()))));

        Map<String, Object> learn = new LinkedHashMap<>();
        learn.put("subject", playerId);
        learn.put("topic", "learned_secret");
        learn.put("secretId", secretId);
        learn.put("how", "他告诉我他是" + keyword);
        learn.put("confidence", "known");
        learn.put("importance", 0.8);
        Map<String, Object> about = new LinkedHashMap<>();
        about.put("subject", playerId);
        about.put("topic", "about_other");
        about.put("knownAs", newKnownAs);
        about.put("how", "他亲口说自己是" + keyword);
        about.put("confidence", "known");
        Map<String, Object> agentOut = new LinkedHashMap<>();
        agentOut.put("actor", contactActor.getId());
        agentOut.put("speech", keyword + "？行，我嘴严。您要盯谁？");
        agentOut.put("action", "用抹布盖住柜台上的钱，压低声音");
        agentOut.put("relations", List.of(learn, about));

        scriptedLlm.enqueue(
                factsResponse(List.of(fact), List.of(contactActor.getId()), deltas),
                om.writeValueAsString(agentOut),
                narrativeResponse(contactActor.getName() + "压低声音：“" + keyword + "？行，我嘴严。”"),
                "{\"time\":\"+10m\"}",
                "{\"pass\":true}");

        Map<String, Object> result = pipeline.run(input);
        assertEquals(6, scriptedLlm.calls());
        List<Map<String, Object>> outFacts = (List<Map<String, Object>>) result.get("facts");
        assertEquals(2, outFacts.size());
        assertTrue(outFacts.stream().anyMatch(f -> contactActor.getId().equals(f.get("actor"))
                && String.valueOf(f.get("result")).contains("我嘴严")));

        SaveState st = save();
        assertTrue(knowledgeService.knowsSecret(contactActor.getId(), secretId, st),
                "本回合刚被告知的秘密应写入运行时客观授权");
        Map<String, Object> imp = knowledgeService.impressionFor(contactActor.getId(), playerId);
        assertEquals(newKnownAs, imp.get("knownAs"));
        List<String> learnedIds = (List<String>) imp.get("knowsSecretIds");
        assertTrue(learnedIds.contains(secretId));

        // reset：运行时秘密授权与关系日志回到初始快照，初始称呼恢复
        pipeline.reset();
        SaveState afterReset = save();
        assertFalse(knowledgeService.knowsSecret(contactActor.getId(), secretId, afterReset));
        assertEquals(initialRelationCount, knowledgeService.relationsOf(contactActor.getId()).size());
        Map<String, Object> restored = knowledgeService.impressionFor(contactActor.getId(), playerId);
        assertEquals(initialKnownAs, restored.get("knownAs"));
        assertEquals(initialImp.get("knowsIdentity"), restored.get("knowsIdentity"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void agentCanRepeatSecretRevealedByProtagonistWithoutExplicitLearning() throws Exception {
        Map<String, Object> pSecret = playerSecret();
        String secretId = String.valueOf(pSecret.get("id"));
        String keyword = firstKeyword(pSecret);
        assertFalse(knowledgeService.knowsSecret(contactActor.getId(), secretId, save()));

        String input = "我向" + contactActor.getName() + "亮明自己是" + keyword + "的人，让他别慌。";
        Map<String, Object> fact = withPerceived(playerFact("向" + contactActor.getName() + "亮明自己是" + keyword,
                contactActor.getName() + "愣了一下"), playerId, contactActor.getId());
        Map<String, Object> deltas = new LinkedHashMap<>();
        deltas.put("time", "+10m");
        deltas.put("newEvents", List.of(Map.of(
                "summary", "沈砚向" + contactActor.getName() + "亮明自己是" + keyword + "的人",
                "witnessed_by", List.of(playerId, contactActor.getId()))));
        Map<String, Object> agentOut = new LinkedHashMap<>();
        agentOut.put("actor", contactActor.getId());
        agentOut.put("speech", keyword + "？行，我嘴严。您要盯谁？");
        agentOut.put("action", "后退半步，压低声音");
        agentOut.put("relations", List.of());

        scriptedLlm.enqueue(
                factsResponse(List.of(fact), List.of(contactActor.getId()), deltas),
                om.writeValueAsString(agentOut),
                narrativeResponse(contactActor.getName() + "压低声音：“" + keyword + "？行，我嘴严。”"),
                "{\"time\":\"+10m\"}",
                "{\"pass\":true}");

        Map<String, Object> result = pipeline.run(input);
        assertEquals(6, scriptedLlm.calls());
        List<Map<String, Object>> outFacts = (List<Map<String, Object>>) result.get("facts");
        assertTrue(outFacts.stream().anyMatch(f -> contactActor.getId().equals(f.get("actor"))
                && String.valueOf(f.get("result")).contains("我嘴严")),
                "沈砚当众亮明身份后，在场角色 Agent 复述该关键词不应被误判为泄密");
        assertTrue(knowledgeService.knowsSecret(contactActor.getId(), secretId, save()),
                "本回合现场听到的秘密应自动写入运行时已知秘密");

        pipeline.reset();
        assertFalse(knowledgeService.knowsSecret(contactActor.getId(), secretId, save()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void playerDisclosureWritesCurrentSecretsLedgerAndGrantsOnlyHearers() throws Exception {
        Map<String, Object> pSecret = playerSecret();
        String secretId = String.valueOf(pSecret.get("id"));
        String keyword = firstKeyword(pSecret);
        assertFalse(knowledgeService.knowsSecret(contactActor.getId(), secretId, save()));
        assertFalse(knowledgeService.knowsSecret(hiddenActor.getId(), secretId, save()));

        String input = "我向" + contactActor.getName() + "亮明自己是" + keyword + "的人，让他别慌。";
        Map<String, Object> fact = withPerceived(playerFact(
                "向" + contactActor.getName() + "和" + hiddenActor.getName() + "亮明自己是" + keyword + "的人",
                contactActor.getName() + "听见了，" + hiddenActor.getName() + "背对着没听见"), playerId, contactActor.getId());
        Map<String, Object> deltas = new LinkedHashMap<>();
        deltas.put("time", "+10m");
        deltas.put("newEvents", List.of(Map.of(
                "summary", "沈砚向" + contactActor.getName() + "亮明自己是" + keyword + "的人",
                "witnessed_by", List.of(playerId, contactActor.getId()))));
        String contactReply = "{\"actor\":\"" + contactActor.getId() + "\",\"speech\":\"行，我嘴严，这事我不外传。\",\"action\":\"压低声音\",\"relations\":[]}";
        String hiddenReply = "{\"actor\":\"" + hiddenActor.getId() + "\",\"speech\":\"我什么也没听见。\",\"action\":\"继续看别处\",\"relations\":[]}";
        scriptedLlm.enqueue(
                factsResponse(List.of(fact), List.of(contactActor.getId(), hiddenActor.getId()), deltas),
                contactReply, hiddenReply,
                narrativeResponse(contactActor.getName() + "压低声音回应。"),
                "{\"time\":\"+10m\"}",
                "{\"pass\":true}");

        Map<String, Object> result = pipeline.run(input);

        SaveState st = save();
        List<Map<String, Object>> exposures = (List<Map<String, Object>>) st.getData().get("secretExposures");
        assertNotNull(exposures);
        Map<String, Object> exp = exposures.stream().filter(e -> secretId.equals(e.get("secretId"))).findFirst().orElseThrow();
        assertEquals(playerId, exp.get("revealedBy"));
        assertTrue(((List<String>) exp.get("present")).containsAll(List.of(playerId, contactActor.getId(), hiddenActor.getId())));
        List<String> heard = (List<String>) exp.get("heardBy");
        assertTrue(heard.contains(contactActor.getId()), "感知到沈砚 fact 的在场角色应被列为听到");
        assertFalse(heard.contains(hiddenActor.getId()), "在场但没感知到的角色不能列为听到");
        assertFalse(heard.contains(playerId));

        assertTrue(knowledgeService.knowsSecret(contactActor.getId(), secretId, st));
        assertFalse(knowledgeService.knowsSecret(hiddenActor.getId(), secretId, st));
        List<Map<String, Object>> savedFacts = (List<Map<String, Object>>) st.getData().get("lastFacts");
        assertTrue(savedFacts.stream().anyMatch(f -> contactActor.getId().equals(f.get("actor"))
                && String.valueOf(f.get("result")).contains("我嘴严")));
        assertTrue(scriptedLlm.prompts().stream().anyMatch(p -> p.contains("未能完整听到/看到") && p.contains(hiddenActor.getName())),
                "没听到的角色 Agent 应只看到未完整感知提示");

        // 过滤器文件 + 访问监测日志
        Path currentTxt = Path.of(secretsDir, "current-secrets.txt");
        assertTrue(Files.exists(currentTxt));
        Path contactKnowledgeFile = Path.of(secretsDir, "characters", contactActor.getId() + ".json");
        assertTrue(Files.exists(contactKnowledgeFile), "听到秘密的角色应生成自己的派生知识日志");
        String contactKnowledge = Files.readString(contactKnowledgeFile);
        assertTrue(contactKnowledge.contains(secretId));
        assertTrue(contactKnowledge.contains("\"source\""));
        String txt = Files.readString(currentTxt);
        assertTrue(txt.contains("[秘密] " + secretId));
        String heardLine = txt.lines().filter(l -> l.contains("听到：")).filter(l -> !l.contains("未听到")).findFirst().orElse("");
        assertTrue(heardLine.contains(contactActor.getName()));
        String notHeardLine = txt.lines().filter(l -> l.contains("在场但未听到：")).findFirst().orElse("");
        assertTrue(notHeardLine.contains(hiddenActor.getName()));
        Path accessLog = Path.of(secretsDir, "secret-access.log");
        assertTrue(Files.exists(accessLog));
        List<String> lines = Files.readAllLines(accessLog);
        String contactLog = lines.stream().filter(l -> l.contains(contactActor.getId())).findFirst().orElse("");
        assertTrue(contactLog.contains(secretId), "访问日志应记录听到秘密的角色读取了该秘密");
        String hiddenLog = lines.stream().filter(l -> l.contains(hiddenActor.getId())).findFirst().orElse("");
        assertFalse(hiddenLog.contains(secretId), "没听到的角色不应在访问日志里拿到该秘密");

        pipeline.reset();
        SaveState reset = save();
        assertFalse(reset.getData().containsKey("secretExposures"));
        assertFalse(reset.getData().containsKey("secretKnowledgeLog"));
        assertFalse(reset.getData().containsKey("secretKnowledge"));
        assertFalse(Files.exists(currentTxt), "reset 应清理当前秘密暴露文件");
        assertFalse(Files.exists(contactKnowledgeFile), "reset 应清理角色派生知识日志");
    }

    @Test
    @SuppressWarnings("unchecked")
    void npcFactRevelationCreatesExposureForHearersAndPersistsNextTurn() throws Exception {
        Map<String, Object> hiddenSecret = knowledgeService.secretsOf(hiddenActor).get(0);
        String hiddenSid = String.valueOf(hiddenSecret.get("id"));
        String keyword = firstKeyword(hiddenSecret);
        assertFalse(knowledgeService.knowsSecret(playerId, hiddenSid, save()));
        assertFalse(knowledgeService.knowsSecret(localAlly.getId(), hiddenSid, save()));

        // GM 事实里 NPC 自己说出秘密：只有 perceived_by 里的听者（沈砚）听到；在场队友没感知到
        Map<String, Object> npcReveal = withPerceived(
                actorFact(hiddenActor, "压低声音说出自己的来历", "提到自己是" + keyword + "的人"),
                hiddenActor.getId(), playerId);
        Map<String, Object> playerObserve = withPerceived(
                playerFact("循声看向" + hiddenActor.getName(), "对方已经闭口不言"),
                playerId, localAlly.getId());
        scriptedLlm.enqueue(
                factsResponse(List.of(playerObserve, npcReveal), List.of(), Map.of("time", "+10m")),
                narrativeResponse("街角传来一声低语，随后安静下来。"),
                "{\"time\":\"+10m\"}",
                "{\"pass\":true}");

        pipeline.run("我循声看过去。");
        assertEquals(5, scriptedLlm.calls(), "没有角色 Agent 被选中时只调用事实/叙事/记录/双审校小组");

        SaveState st = save();
        List<Map<String, Object>> exposures = (List<Map<String, Object>>) st.getData().get("secretExposures");
        assertNotNull(exposures);
        Map<String, Object> exp = exposures.stream()
                .filter(e -> hiddenSid.equals(e.get("secretId")) && hiddenActor.getId().equals(e.get("revealedBy")))
                .findFirst().orElseThrow();
        assertTrue(((List<String>) exp.get("sources")).contains("fact"));
        List<String> present = (List<String>) exp.get("present");
        List<String> heard = (List<String>) exp.get("heardBy");
        assertTrue(present.containsAll(List.of(playerId, localAlly.getId(), hiddenActor.getId())));
        assertTrue(heard.contains(playerId), "感知到该事实的在场角色应被授权");
        assertFalse(heard.contains(localAlly.getId()), "在场但未感知到事实的队友不能算听到");
        assertFalse(heard.contains(hiddenActor.getId()), "揭示者本人不列入 heardBy");
        Actor remote = actorRepo.findAll().stream().filter(viewBuilder::isRemoteActor).findFirst().orElseThrow();
        assertFalse(present.contains(remote.getId()), "远程角色不在场");
        assertFalse(heard.contains(remote.getId()));

        assertTrue(knowledgeService.knowsSecret(playerId, hiddenSid, st));
        assertFalse(knowledgeService.knowsSecret(localAlly.getId(), hiddenSid, st));
        // 听到秘密的沈砚自己的日志/印象同步更新（不依赖是否调用角色 Agent）
        Map<String, Object> playerImps = knowledgeService.impressionsOf(playerId, st);
        Map<String, Object> hiddenImp = playerImps.get(hiddenActor.getId()) instanceof Map<?, ?> m ? (Map<String, Object>) m : null;
        assertNotNull(hiddenImp, "学到 NPC 秘密后应更新对该角色的印象");
        assertTrue(((List<String>) hiddenImp.get("knowsSecretIds")).contains(hiddenSid));
        Map<String, Object> playerView = viewBuilder.buildView(st, playerActor);
        List<Map<String, Object>> playerKnown = (List<Map<String, Object>>) playerView.get("knownOtherSecrets");
        Map<String, Object> hiddenKnown = playerKnown.stream()
                .filter(k -> hiddenSid.equals(k.get("secretId"))).findFirst().orElseThrow();
        assertEquals("exposure", hiddenKnown.get("source"));
        assertEquals(hiddenActor.getId(), hiddenKnown.get("revealedBy"));
        assertNotNull(hiddenKnown.get("how"));

        // 下一回合授权仍从落库台账生效，不会误授权给没听到的队友/远程角色
        scriptedLlm.enqueue(
                factsResponse(List.of(playerFact("继续观察街角", "街上安静")), List.of(), Map.of("time", "+5m")),
                narrativeResponse("街上安静下来。"),
                "{\"time\":\"+5m\"}",
                "{\"pass\":true}");
        pipeline.run("我再观察一会儿。");
        SaveState st2 = save();
        assertTrue(knowledgeService.knowsSecret(playerId, hiddenSid, st2), "暴露授权应跨回合保留");
        assertFalse(knowledgeService.knowsSecret(localAlly.getId(), hiddenSid, st2));
        assertFalse(knowledgeService.knowsSecret(remote.getId(), hiddenSid, st2));
    }

    @Test
    @SuppressWarnings("unchecked")
    void agentOutputRevelationCreatesExposureForPresentListenersOnly() throws Exception {
        Map<String, Object> contactSecret = knowledgeService.secretsOf(contactActor).get(0);
        String contactSid = String.valueOf(contactSecret.get("id"));
        String keyword = firstKeyword(contactSecret);
        Actor remote = actorRepo.findAll().stream().filter(viewBuilder::isRemoteActor).findFirst().orElseThrow();
        assertFalse(knowledgeService.knowsSecret(localAlly.getId(), contactSid, save()));
        assertFalse(knowledgeService.knowsSecret(remote.getId(), contactSid, save()));

        Map<String, Object> fact = withPerceived(
                playerFact("低声问" + contactActor.getName() + "有没有新消息", contactActor.getName() + "擦了擦杯子"),
                playerId, contactActor.getId());
        // 另一地点/未被选中角色出现在 facts 里，也不能因 Agent 公开台词被误算为在场听到
        Map<String, Object> unrelatedNpcFact = withPerceived(
                actorFact(hiddenActor, "在别处打听消息", "无人注意"),
                hiddenActor.getId());
        unrelatedNpcFact.put("visible", "hidden");
        Map<String, Object> agentOut = new LinkedHashMap<>();
        agentOut.put("actor", contactActor.getId());
        agentOut.put("speech", "我只是个卖报纸的，不是" + keyword + "。");
        agentOut.put("action", "用抹布盖住柜台");
        agentOut.put("relations", List.of());
        scriptedLlm.enqueue(
                factsResponse(List.of(fact, unrelatedNpcFact), List.of(contactActor.getId()), Map.of("time", "+10m")),
                om.writeValueAsString(agentOut),
                narrativeResponse(contactActor.getName() + "用抹布盖住了柜台。"),
                "{\"time\":\"+10m\"}",
                "{\"pass\":true}");

        Map<String, Object> result = pipeline.run(contactActor.getName() + "，最近有什么消息？");
        assertEquals(6, scriptedLlm.calls());
        assertTrue(String.valueOf(result.get("facts")).contains(keyword), "通过硬校验的自述可以进入公开事实");

        SaveState st = save();
        List<Map<String, Object>> exposures = (List<Map<String, Object>>) st.getData().get("secretExposures");
        assertNotNull(exposures);
        Map<String, Object> exp = exposures.stream()
                .filter(e -> contactSid.equals(e.get("secretId")) && contactActor.getId().equals(e.get("revealedBy")))
                .findFirst().orElseThrow();
        assertTrue(((List<String>) exp.get("sources")).contains("agent_output"));
        List<String> present = (List<String>) exp.get("present");
        List<String> heard = (List<String>) exp.get("heardBy");
        assertTrue(present.containsAll(List.of(playerId, localAlly.getId(), contactActor.getId())));
        assertFalse(present.contains(remote.getId()), "远程角色不应被算作在场");
        assertTrue(heard.contains(playerId));
        assertTrue(heard.contains(localAlly.getId()), "在场听到公开台词的角色应获得授权");
        assertFalse(heard.contains(contactActor.getId()), "揭示者本人不列入 heardBy");
        assertFalse(heard.contains(remote.getId()));
        assertFalse(present.contains(hiddenActor.getId()), "只在别处 facts 出现的角色不算在场");
        assertFalse(heard.contains(hiddenActor.getId()));

        assertTrue(knowledgeService.knowsSecret(localAlly.getId(), contactSid, st));
        assertFalse(knowledgeService.knowsSecret(remote.getId(), contactSid, st));
        assertFalse(knowledgeService.knowsSecret(hiddenActor.getId(), contactSid, st));
        // 没被调用但听到公开台词的在场队友：也写进自己的知识日志、relations、impressions
        Map<String, Object> logMap = (Map<String, Object>) st.getData().get("secretKnowledgeLog");
        assertNotNull(logMap);
        List<Map<String, Object>> allyLog = (List<Map<String, Object>>) logMap.get(localAlly.getId());
        assertNotNull(allyLog, "听到秘密的角色应有自己的知识日志");
        Map<String, Object> allyEntry = allyLog.stream().filter(x -> contactSid.equals(x.get("secretId"))).findFirst().orElseThrow();
        assertEquals("exposure", allyEntry.get("source"));
        assertEquals(contactActor.getId(), allyEntry.get("revealedBy"));
        Map<String, Object> allyImp = knowledgeService.impressionFor(localAlly.getId(), contactActor.getId());
        assertTrue(((List<String>) allyImp.get("knowsSecretIds")).contains(contactSid),
                "角色印象里的 knowsSecretIds 应与实际授权一致");
        assertTrue(knowledgeService.relationsOf(localAlly.getId()).stream().anyMatch(r ->
                "learned_secret".equals(r.get("topic")) && contactSid.equals(r.get("secretId"))),
                "角色自己的 relations 日志应自动记录 learned_secret");
        Map<String, Object> allyView = viewBuilder.buildView(st, actorRepo.findById(localAlly.getId()).orElseThrow());
        List<Map<String, Object>> allyKnown = (List<Map<String, Object>>) allyView.get("knownOtherSecrets");
        Map<String, Object> contactKnown = allyKnown.stream().filter(k -> contactSid.equals(k.get("secretId"))).findFirst().orElseThrow();
        assertEquals("exposure", contactKnown.get("source"));
        assertEquals(contactActor.getId(), contactKnown.get("revealedBy"));
        assertNotNull(contactKnown.get("how"));
        String allyPrompt = characterInputBuilder.buildInput(st, actorRepo.findById(localAlly.getId()).orElseThrow(), allyView, "你怎么看？", om.createArrayNode());
        assertTrue(allyPrompt.contains("来源：") && allyPrompt.contains("回合得知"), "角色 prompt 应带已知秘密的来源信息");
        Path allyFile = Path.of(secretsDir, "characters", localAlly.getId() + ".json");
        assertTrue(Files.exists(allyFile), "听到秘密的队友应生成自己的派生知识日志文件");
        assertTrue(Files.readString(allyFile).contains(contactSid));

        String txt = Files.readString(Path.of(secretsDir, "current-secrets.txt"));
        assertTrue(txt.contains("[秘密] " + contactSid));
        assertTrue(txt.contains("证据来源：[agent_output]"));

        // 即使暴露展示列表与兼容缓存被清空，知识日志主数据源仍保留角色级授权
        st.getData().remove("secretExposures");
        st.getData().remove("secretKnowledge");
        saveRepo.save(st);
        SaveState trimmed = save();
        assertTrue(knowledgeService.knowsSecret(localAlly.getId(), contactSid, trimmed),
                "清空 exposure 展示与 secretKnowledge 缓存后仍应由 secretKnowledgeLog 保留授权");
        assertFalse(knowledgeService.knowsSecret(hiddenActor.getId(), contactSid, trimmed));
    }

    @Test
    @SuppressWarnings("unchecked")
    void npcAgentRevealAllowsOtherAgentToCiteSecretSameTurnAndPersistsLedger() throws Exception {
        Map<String, Object> hiddenSecret = knowledgeService.secretsOf(hiddenActor).get(0);
        String hiddenSid = String.valueOf(hiddenSecret.get("id"));
        String keyword = firstKeyword(hiddenSecret);
        assertFalse(knowledgeService.knowsSecret(contactActor.getId(), hiddenSid, save()));

        Map<String, Object> fact = withPerceived(
                playerFact("让两人都说说来历", "两人沉默片刻"),
                playerId, contactActor.getId());
        // 两个并行角色输出同样的关键词：只有秘密主人 A 先通过，B 的引用应借同回合临时可引用集合放行
        String reply = "{\"speech\":\"我承认，我是" + keyword + "的人。\",\"action\":\"压低声音\",\"relations\":[]}";
        scriptedLlm.enqueue(
                factsResponse(List.of(fact), List.of(contactActor.getId(), hiddenActor.getId()), Map.of("time", "+10m")),
                reply, reply,
                narrativeResponse("两人压低声音交谈。"),
                "{\"time\":\"+10m\"}",
                "{\"pass\":true}");

        Map<String, Object> result = pipeline.run("你们两个，把来历说清楚。");
        assertEquals(7, scriptedLlm.calls());
        List<Map<String, Object>> outFacts = (List<Map<String, Object>>) result.get("facts");
        assertTrue(outFacts.stream().anyMatch(f -> contactActor.getId().equals(f.get("actor"))
                        && String.valueOf(f.get("result")).contains(keyword)),
                "B 引用 A 当回合暴露的秘密不应被硬拦截");
        SaveState st = save();
        List<Map<String, Object>> savedFacts = (List<Map<String, Object>>) st.getData().get("lastFacts");
        assertTrue(savedFacts.stream().anyMatch(f -> hiddenActor.getId().equals(f.get("actor"))
                        && String.valueOf(f).contains(keyword)), "秘密主人 A 的输出也应通过校验并写入事实清单");
        List<Map<String, Object>> exposures = (List<Map<String, Object>>) st.getData().get("secretExposures");
        assertNotNull(exposures);
        Map<String, Object> aExp = exposures.stream()
                .filter(e -> hiddenSid.equals(e.get("secretId")) && hiddenActor.getId().equals(e.get("revealedBy")))
                .findFirst().orElseThrow();
        assertTrue(((List<String>) aExp.get("sources")).contains("agent_output"));
        assertTrue(((List<String>) aExp.get("heardBy")).contains(contactActor.getId()),
                "A 公开说出秘密后，同场 B 应进入 heardBy");
        assertTrue(knowledgeService.knowsSecret(contactActor.getId(), hiddenSid, st));
        Map<String, Object> logMap = (Map<String, Object>) st.getData().get("secretKnowledgeLog");
        List<Map<String, Object>> bLog = (List<Map<String, Object>>) logMap.get(contactActor.getId());
        assertNotNull(bLog);
        assertTrue(bLog.stream().anyMatch(e -> hiddenSid.equals(e.get("secretId"))
                && hiddenActor.getId().equals(e.get("revealedBy"))));
    }

    @Test
    @SuppressWarnings("unchecked")
    void npcFactRevealGrantsListeningAgentSameTurnWhenSelectedViaDeltas() throws Exception {
        Map<String, Object> hiddenSecret = knowledgeService.secretsOf(hiddenActor).get(0);
        String hiddenSid = String.valueOf(hiddenSecret.get("id"));
        String keyword = firstKeyword(hiddenSecret);
        assertFalse(knowledgeService.knowsSecret(contactActor.getId(), hiddenSid, save()));

        Map<String, Object> playerFact = withPerceived(
                playerFact("在街角观察", "远处有人低语"), playerId);
        Map<String, Object> npcReveal = withPerceived(
                actorFact(hiddenActor, "对" + contactActor.getName() + "压低声音交代来历", "提到自己是" + keyword + "的人"),
                hiddenActor.getId(), contactActor.getId());
        npcReveal.put("visible", "hidden");
        Map<String, Object> deltas = new LinkedHashMap<>();
        deltas.put("time", "+10m");
        deltas.put("character_agents", List.of(contactActor.getId()));

        Map<String, Object> agentOut = new LinkedHashMap<>();
        agentOut.put("actor", contactActor.getId());
        agentOut.put("speech", "你是" + keyword + "的人？我记住了。");
        agentOut.put("action", "点头");
        agentOut.put("relations", List.of());
        scriptedLlm.enqueue(
                factsResponse(List.of(playerFact, npcReveal), null, deltas),
                om.writeValueAsString(agentOut),
                narrativeResponse("街角传来压低的交谈声。"),
                "{\"time\":\"+10m\"}",
                "{\"pass\":true}");

        Map<String, Object> result = pipeline.run("我继续在街角观察。");
        assertEquals(6, scriptedLlm.calls());
        List<Map<String, Object>> outFacts = (List<Map<String, Object>>) result.get("facts");
        assertTrue(outFacts.stream().anyMatch(f -> contactActor.getId().equals(f.get("actor"))
                        && String.valueOf(f.get("result")).contains(keyword)),
                "听到 NPC fact 暴露秘密的 B 同回合引用不应被拦截");

        SaveState st = save();
        List<Map<String, Object>> exposures = (List<Map<String, Object>>) st.getData().get("secretExposures");
        Map<String, Object> aExp = exposures.stream()
                .filter(e -> hiddenSid.equals(e.get("secretId")) && hiddenActor.getId().equals(e.get("revealedBy")))
                .findFirst().orElseThrow();
        assertTrue(((List<String>) aExp.get("sources")).contains("fact"));
        assertTrue(((List<String>) aExp.get("heardBy")).contains(contactActor.getId()));
        assertFalse(((List<String>) aExp.get("heardBy")).contains(playerId),
                "hidden fact 中未感知的玩家不应被列为听到");
        assertTrue(knowledgeService.knowsSecret(contactActor.getId(), hiddenSid, st));
        String txt = Files.readString(Path.of(secretsDir, "current-secrets.txt"));
        assertTrue(txt.contains("说出者：" + hiddenActor.getName()) || txt.contains("说出者：" + hiddenActor.getName()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void legacySecretCacheMigratesIntoKnowledgeLog() {
        Map<String, Object> hiddenSecret = knowledgeService.secretsOf(hiddenActor).get(0);
        String hiddenSid = String.valueOf(hiddenSecret.get("id"));
        SaveState st = save();
        // 模拟旧存档：只有 secretKnowledge，没有 secretKnowledgeLog
        Map<String, Object> legacy = new LinkedHashMap<>();
        legacy.put(contactActor.getId(), new ArrayList<>(List.of(hiddenSid)));
        st.getData().put("secretKnowledge", legacy);
        st.getData().remove("secretKnowledgeLog");
        st.getData().remove("secretExposures");
        assertFalse(st.getData().containsKey("secretKnowledgeLog"));
        assertTrue(knowledgeService.knowsSecret(contactActor.getId(), hiddenSid, st), "旧缓存仍可读");

        int migrated = secretKnowledgeService.migrateLegacyState(st);
        assertTrue(migrated >= 1);
        Map<String, Object> log = (Map<String, Object>) st.getData().get("secretKnowledgeLog");
        assertNotNull(log, "迁移后应生成 secretKnowledgeLog");
        List<Map<String, Object>> entries = (List<Map<String, Object>>) log.get(contactActor.getId());
        assertNotNull(entries);
        Map<String, Object> entry = entries.stream().filter(e -> hiddenSid.equals(e.get("secretId"))).findFirst().orElseThrow();
        assertEquals("legacy", entry.get("source"));
        assertTrue(knowledgeService.knowsSecret(contactActor.getId(), hiddenSid, st));
        // 幂等：再次迁移不重复追加
        int before = entries.size();
        assertEquals(0, secretKnowledgeService.migrateLegacyState(st));
        assertEquals(before, ((List<?>) ((Map<?, ?>) st.getData().get("secretKnowledgeLog")).get(contactActor.getId())).size());
    }

    @Test
    void preGenerationPromptLeakSkipsAgentCallAndAccessAudit() throws Exception {
        Map<String, Object> hiddenSecret = knowledgeService.secretsOf(hiddenActor).get(0);
        String keyword = firstKeyword(hiddenSecret);
        String obfuscated = obfuscateWithZeroWidth(keyword);
        Map<String, Object> rel = new LinkedHashMap<>();
        rel.put("source", "runtime");
        rel.put("observer", localAlly.getId());
        rel.put("subject", playerId);
        rel.put("topic", "about_other");
        rel.put("how", "他压低声音提到" + obfuscated + "这个词");
        rel.put("confidence", "suspected");
        rel.put("importance", 0.5);
        rel.put("keyEvent", false);
        knowledgeService.appendRelation(localAlly, rel, 1);

        scriptedLlm.enqueue(
                factsResponse(List.of(playerFact("询问" + localAlly.getName() + "刚才的传闻", localAlly.getName() + "迟疑")),
                        List.of(localAlly.getId()), Map.of("time", "+10m")),
                narrativeResponse("搭档迟疑片刻，没有接话。"),
                "{\"time\":\"+10m\"}",
                "{\"pass\":true}");

        Map<String, Object> result = pipeline.run(localAlly.getName() + "，你刚才听说了什么？");
        assertEquals(5, scriptedLlm.calls(), "生成前检测到 prompt 含未授权秘密时应跳过该角色 Agent 调用");
        assertTrue(scriptedLlm.prompts().stream().noneMatch(p -> p.contains("你是本次跑团中的角色 Agent")));
        assertEquals(1, ((List<?>) result.get("facts")).size());
        Path accessLog = Path.of(secretsDir, "secret-access.log");
        if (Files.exists(accessLog)) {
            assertTrue(Files.readAllLines(accessLog).stream().noneMatch(l -> l.contains(localAlly.getId())),
                    "被生成前硬拦截的角色不应出现在秘密访问审计里");
        }
        Path auditFile = Path.of(auditDir, "prompts/turn-0001.txt");
        assertTrue(Files.exists(auditFile), "生成前硬拦截也应写入本地 prompt 审计");
        String auditText = Files.readString(auditFile);
        assertTrue(auditText.contains("status=BLOCKED"));
        assertTrue(auditText.contains("stage=character_agent:" + localAlly.getId()));
    }

    @Test
    void scenarioImportClearsRuntimeSecretsAndPromptAuditFiles() throws Exception {
        Path secretFile = Path.of(secretsDir, "current-secrets.txt");
        Path charsDir = Path.of(secretsDir, "characters");
        Path charFile = charsDir.resolve("stale.json");
        Path auditFile = Path.of(auditDir, "prompts", "turn-0001.txt");
        Files.createDirectories(charsDir);
        Files.createDirectories(auditFile.getParent());
        Files.writeString(secretFile, "stale-secret");
        Files.writeString(charFile, "{}");
        Files.writeString(auditFile, "stale-audit");

        byte[] zip = scenarioArchiveService.exportZip();
        scenarioArchiveService.importZip(zip);

        assertFalse(Files.exists(secretFile), "导入剧本后旧 current-secrets 不应残留");
        assertFalse(Files.exists(charFile), "导入剧本后旧角色知识派生文件不应残留");
        assertFalse(Files.exists(auditFile), "导入剧本后旧 prompt 审计不应残留");
        assertEquals(0, SaveStateData.of(save()).turnNo());
    }

    @Test
    @SuppressWarnings("unchecked")
    void heardByIncludesExplicitPerceiverOutsidePresentList() throws Exception {
        SaveState st = save();
        Actor remote = actorRepo.findAll().stream().filter(viewBuilder::isRemoteActor).findFirst().orElseThrow();
        Map<String, Object> hiddenSecret = knowledgeService.secretsOf(hiddenActor).get(0);
        String sid = String.valueOf(hiddenSecret.get("id"));
        String keyword = firstKeyword(hiddenSecret);
        Map<String, Object> fact = actorFact(hiddenActor, "低声说出自己的来历", "提到自己是" + keyword + "的人");
        fact.put("visible", "hidden");
        fact.put("perceived_by", List.of(hiddenActor.getId(), remote.getId()));
        com.fasterxml.jackson.databind.node.ArrayNode facts = om.createArrayNode();
        facts.add(om.valueToTree(fact));

        List<Map<String, Object>> exposures = secretExposureService.detectPlayerExposures(st, "", facts, null);
        Map<String, Object> exp = exposures.stream()
                .filter(e -> sid.equals(e.get("secretId")) && hiddenActor.getId().equals(e.get("revealedBy")))
                .findFirst().orElseThrow();
        assertTrue(((List<String>) exp.get("heardBy")).contains(remote.getId()),
                "明确在 perceived_by 中的听者即使不在 present 名单也应进入 heardBy");
        assertFalse(((List<String>) exp.get("present")).contains(remote.getId()));
    }

    @Test
    void turnWithoutExposuresRefreshesCurrentSecretsSnapshotToEmpty() throws Exception {
        scriptedLlm.enqueue(
                factsResponse(List.of(playerFact("安静等待", "四周无事")), List.of(), Map.of("time", "+10m")),
                narrativeResponse("你安静地等待了一会儿。"),
                "{\"time\":\"+10m\"}",
                "{\"pass\":true}");
        pipeline.run("我安静等待。");
        Path jsonFile = Path.of(secretsDir, "current-secrets.json");
        Path txtFile = Path.of(secretsDir, "current-secrets.txt");
        assertTrue(Files.exists(jsonFile));
        Map<?, ?> doc = om.readValue(Files.readString(jsonFile), Map.class);
        assertEquals(1, ((Number) doc.get("turn")).intValue());
        assertTrue(((List<?>) doc.get("exposures")).isEmpty(), "无暴露回合应写出空 exposure 快照而不是保留旧回合文件");
        assertTrue(Files.readString(txtFile).contains("当前秘密暴露文本"));
    }

    @Test
    void agentRelationAppliedWithoutNewEvents() throws Exception {
        int before = knowledgeService.relationsOf(localAlly.getId()).size();
        Map<String, Object> relation = new LinkedHashMap<>();
        relation.put("subject", playerId);
        relation.put("topic", "attitude");
        relation.put("to", "trusted");
        relation.put("how", "搭档询问下一步怎么办，我建议先观察再行动");
        relation.put("confidence", "known");
        Map<String, Object> agentOut = new LinkedHashMap<>();
        agentOut.put("actor", localAlly.getId());
        agentOut.put("speech", "建议先观察再行动。");
        agentOut.put("action", "压低声音");
        agentOut.put("relations", List.of(relation));
        Map<String, Object> deltas = new LinkedHashMap<>();
        deltas.put("time", "+10m");
        // 注意：没有 newEvents
        scriptedLlm.enqueue(
                factsResponse(List.of(withPerceived(
                                playerFact("询问" + localAlly.getName() + "下一步怎么办", localAlly.getName() + "想了想"),
                                playerId, localAlly.getId())),
                        List.of(localAlly.getId()), deltas),
                om.writeValueAsString(agentOut),
                narrativeResponse(localAlly.getName() + "建议先观察再行动。"),
                "{\"time\":\"+10m\"}",
                "{\"pass\":true}");
        pipeline.run("我问" + localAlly.getName() + "下一步怎么办。");
        List<Map<String, Object>> rels = knowledgeService.relationsOf(localAlly.getId());
        assertTrue(rels.size() > before);
        assertTrue(rels.stream().anyMatch(r -> "attitude".equals(r.get("topic"))
                && "trusted".equals(r.get("to"))
                && String.valueOf(r.get("how")).contains("建议先观察")));
    }

    @Test
    @SuppressWarnings("unchecked")
    void rollbackRestoresActorSecretsAndPromptAuditFiles() throws Exception {
        Map<String, Object> pSecret = playerSecret();
        String secretId = String.valueOf(pSecret.get("id"));
        String keyword = firstKeyword(pSecret);
        String input = "我向" + contactActor.getName() + "亮明自己是" + keyword + "的人，让他别慌。";
        Map<String, Object> fact = withPerceived(playerFact(
                "向" + contactActor.getName() + "亮明自己是" + keyword + "的人", contactActor.getName() + "愣了一下"),
                playerId, contactActor.getId());
        Map<String, Object> deltas = new LinkedHashMap<>();
        deltas.put("time", "+10m");
        deltas.put("newEvents", List.of(Map.of(
                "summary", "沈砚向" + contactActor.getName() + "亮明自己是" + keyword + "的人",
                "witnessed_by", List.of(playerId, contactActor.getId()))));
        String contactReply = "{\"actor\":\"" + contactActor.getId() + "\",\"speech\":\"行，我嘴严。\",\"action\":\"压低声音\",\"relations\":[]}";
        scriptedLlm.enqueue(
                factsResponse(List.of(fact), List.of(contactActor.getId()), deltas),
                contactReply,
                narrativeResponse(contactActor.getName() + "压低声音回应。"),
                "{\"time\":\"+10m\"}",
                "{\"pass\":true}");
        pipeline.run(input);

        Path currentTxt = Path.of(secretsDir, "current-secrets.txt");
        Path auditFile = Path.of(auditDir, "prompts", "turn-0001.txt");
        Path knowledgeFile = Path.of(secretsDir, "characters", contactActor.getId() + ".json");
        assertTrue(Files.exists(currentTxt));
        assertTrue(Files.exists(auditFile));
        assertTrue(Files.exists(knowledgeFile));
        assertTrue(knowledgeService.knowsSecret(contactActor.getId(), secretId, save()));

        Map<String, Object> res = pipeline.rollback(1);
        assertEquals(0, res.get("turnNo"));
        SaveState st = save();
        assertEquals(0, SaveStateData.of(st).turnNo());
        assertFalse(st.getData().containsKey("secretExposures"));
        assertFalse(knowledgeService.knowsSecret(contactActor.getId(), secretId, st));
        assertFalse(Files.exists(currentTxt), "回滚到 turn0 后应恢复 reset 后的无暴露状态文件");
        assertFalse(Files.exists(auditFile), "回滚后应移除被回滚回合的 prompt 审计文件");
        assertFalse(Files.exists(knowledgeFile), "回滚后不应保留被回滚回合的角色知识派生文件");
    }

    @Test
    void promptAuditRecordsFullSystemUserAndResponsePerTurnAndClearsOnReset() throws Exception {
        String marker = "AUDIT_INPUT_MARKER_01";
        scriptedLlm.enqueue(
                factsResponse(List.of(playerFact("观察" + marker, "一切如常")), List.of(), Map.of("time", "+10m")),
                narrativeResponse("你观察四周，一切如常。"),
                "{\"time\":\"+10m\"}",
                "{\"pass\":true}");
        pipeline.run("我观察四周 " + marker + "。");
        Path auditFile = Path.of(auditDir, "prompts/turn-0001.txt");
        assertTrue(Files.exists(auditFile), "回合结束后应生成按回合的 prompt 审计文件");
        String text = Files.readString(auditFile);
        assertTrue(text.contains("stage=facts"));
        assertTrue(text.contains("stage=narrative"));
        assertTrue(text.contains("stage=recorder"));
        assertTrue(text.contains("stage=reviewer_knowledge"));
        assertTrue(text.contains("stage=reviewer_narrative"));
        assertTrue(text.contains("--- SYSTEM ---"));
        assertTrue(text.contains("--- USER ---"));
        assertTrue(text.contains("--- RESPONSE ---"));
        assertTrue(text.contains(marker), "审计应保存实际发给模型的完整 user prompt");
        assertTrue(text.contains("观察四周"), "审计应包含模型实际生成内容");
        pipeline.reset();
        assertFalse(Files.exists(auditFile), "reset 应清理当前局 prompt 审计文件");
    }

    @Test
    void protagonistInputOnlyReachesAgentsWhoFullyPerceiveIt() throws Exception {
        String marker = "ONLY_ALLY_SHOULD_HEAR_THIS";
        Map<String, Object> fact = withPerceived(playerFact("低声对" + localAlly.getName() + "说了暗号 " + marker,
                localAlly.getName() + "点头"), playerId, localAlly.getId());
        scriptedLlm.enqueue(
                factsResponse(List.of(fact), List.of(localAlly.getId(), contactActor.getId()), Map.of("time", "+10m")),
                "{\"speech\":\"我听到了。\",\"action\":\"点头\",\"relations\":[]}",
                "{\"speech\":\"我什么也没听见。\",\"action\":\"张望\",\"relations\":[]}",
                narrativeResponse("A quiet exchange."),
                "{\"time\":\"+10m\"}",
                "{\"pass\":true}");

        pipeline.run("低声说暗号 " + marker);

        List<String> agentPrompts = scriptedLlm.prompts().stream()
                .filter(p -> p.contains("你是本次跑团中的角色 Agent"))
                .toList();
        assertEquals(2, agentPrompts.size());
        long heard = agentPrompts.stream().filter(p -> p.contains(marker)).count();
        assertEquals(1, heard, "只有 perceived_by 包含自己的角色 Agent 才能收到沈砚行动原文");
        String withMarker = agentPrompts.stream().filter(p -> p.contains(marker)).findFirst().orElseThrow();
        assertTrue(withMarker.contains(localAlly.getName()));
        String withoutMarker = agentPrompts.stream().filter(p -> !p.contains(marker)).findFirst().orElseThrow();
        assertFalse(withoutMarker.contains(marker));
        assertTrue(withoutMarker.contains("未能完整听到/看到"), "未感知到的角色只能依据自己实际感知到的事实");
    }

    @Test
    void multipleOnSceneAgentsAreMergedAndStayOutsideTransaction() throws Exception {
        String genericA = "{\"speech\":\"我先听着。\",\"action\":\"点头\",\"relations\":[]}";
        String genericB = "{\"speech\":\"我也听着。\",\"action\":\"站到一旁\",\"relations\":[]}";
        scriptedLlm.enqueue(
                factsResponse(List.of(playerFact("同时询问" + localAlly.getName() + "和" + contactActor.getName(),
                                "两人都看着你")),
                        List.of(localAlly.getId(), contactActor.getId()), Map.of("time", "+10m")),
                genericA, genericB,
                narrativeResponse("两人都点了点头。"),
                "{\"time\":\"+10m\"}",
                "{\"pass\":true}");

        Map<String, Object> result = pipeline.run(localAlly.getName() + "、" + contactActor.getName() + "，你们先听着。");
        assertEquals(7, scriptedLlm.calls());
        assertTrue(scriptedLlm.transactionFlags().stream().noneMatch(Boolean::booleanValue));
        List<?> facts = (List<?>) result.get("facts");
        assertEquals(3, facts.size());
        List<String> actors = new ArrayList<>();
        for (Object o : facts) actors.add(String.valueOf(((Map<?, ?>) o).get("actor")));
        assertTrue(actors.contains(localAlly.getId()));
        assertTrue(actors.contains(contactActor.getId()));
    }
}
