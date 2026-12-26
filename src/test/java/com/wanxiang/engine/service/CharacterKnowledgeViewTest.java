package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.domain.event.Memory;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.player.PlayerQueryService;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.store.MemoryStore;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.character.CharacterInputBuilder;
import com.wanxiang.engine.service.character.CharacterMemorySlice;
import com.wanxiang.engine.service.character.CharacterMemoryViewBuilder;
import com.wanxiang.engine.service.character.CharacterViewBuilder;
import com.wanxiang.engine.service.context.ContextBuilder;
import com.wanxiang.engine.service.knowledge.KnowledgeBase;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.knowledge.KnowledgeValidator;
import com.wanxiang.engine.service.turn.TurnPipeline;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:wanxiang_view_test;DB_CLOSE_DELAY=-1;NON_KEYWORDS=DAY,HOUR,MINUTE",
        "spring.jpa.hibernate.ddl-auto=validate",
        "wanxiang.llm.mock=true"
})
class CharacterKnowledgeViewTest {

    private static Path runtimeTemp;

    @DynamicPropertySource
    static void runtimeDirs(DynamicPropertyRegistry registry) throws Exception {
        runtimeTemp = Files.createTempDirectory("wanxiang-runtime-view-");
        Path runtimeRoot = runtimeTemp.resolve("runtime");
        Files.createDirectories(runtimeRoot);
        Files.writeString(runtimeRoot.resolve(".active"), "timecop_1924\n");
        registry.add("wanxiang.runtime-dir", runtimeRoot::toString);
    }

    @Autowired ActorStore actorRepo;
    @Autowired SaveStateStore saveRepo;
    @Autowired RegionCodexService regionCodexService;
    @Autowired PlayerQueryService playerQueryService;
    @Autowired KnowledgeService knowledgeService;
    @Autowired KnowledgeValidator knowledgeValidator;
    @Autowired CharacterViewBuilder viewBuilder;
    @Autowired CharacterInputBuilder characterInputBuilder;
    @Autowired CharacterMemoryViewBuilder memoryViewBuilder;
    @Autowired ContextBuilder contextBuilder;
    @Autowired KnowledgeBase knowledgeBase;
    @Autowired MemoryStore memoryRepo;
    @Autowired ObjectMapper om;

    @Value("${wanxiang.scenarios-dir:scenarios}")
    String scenariosDir;

    private SaveState save() {
        return saveRepo.find(TurnPipeline.SLOT).orElseThrow();
    }

    private Actor player() {
        return actorRepo.findById(save().getPlayerId()).orElseThrow();
    }

    private String playerTrueName() {
        return String.valueOf(knowledgeService.secretInfo(player()).get("trueName"));
    }

    private String playerPublicName() {
        return String.valueOf(knowledgeService.publicInfo(player()).get("publicName"));
    }

    private Map<String, Object> playerSecret() {
        return knowledgeService.secretsOf(player()).get(0);
    }

    private String secretId(Map<String, Object> s) {
        return String.valueOf(s.get("id"));
    }

    private String firstKeyword(Map<String, Object> s) {
        return KnowledgeValidator.keywordsOf(s).get(0);
    }

    private String obfuscateWithZeroWidth(String text) {
        StringBuilder sb = new StringBuilder();
        text.codePoints().forEach(cp -> {
            if (sb.length() > 0) sb.append('\u200B');
            sb.appendCodePoint(cp);
        });
        return sb.toString();
    }

    private String spacedChars(String text) {
        StringBuilder sb = new StringBuilder();
        text.codePoints().forEach(cp -> {
            if (sb.length() > 0) sb.append(' ');
            sb.appendCodePoint(cp);
        });
        return sb.toString();
    }

    /** 玩家未知、且自认为隐藏身份的角色（数据驱动，不写死角色名/ID） */
    private Actor hiddenActor() {
        SaveState st = save();
        return actorRepo.findAll().stream()
                .filter(a -> a.getKind() == ActorKind.INDIVIDUAL && a.getControl() == Control.AI)
                .filter(a -> !viewBuilder.isRemoteActor(a))
                .filter(a -> !knowledgeService.secretsOf(a).isEmpty())
                .filter(a -> !knowledgeService.knownToPlayer(a, st))
                .filter(a -> {
                    String pub = String.valueOf(knowledgeService.publicInfo(a).get("publicName"));
                    return !a.getName().equals(pub);
                })
                .findFirst().orElseThrow();
    }

    /** 随行、非远程、且被授权知道玩家秘密的队友 */
    private Actor localAlly() {
        SaveState st = save();
        String psid = secretId(playerSecret());
        if (st.getData().get("party") instanceof List<?> party) {
            for (Object o : party) {
                Actor a = actorRepo.findById(String.valueOf(o)).orElse(null);
                if (a == null || viewBuilder.isRemoteActor(a)) continue;
                if (knowledgeService.authorizedSecretIds(a.getId(), st).contains(psid)) return a;
            }
        }
        throw new IllegalStateException("缺少随行且知道主角秘密的队友");
    }

    /** 玩家已知、非队伍、有自己的秘密，但不知道玩家秘密与隐藏角色秘密的接触角色 */
    private Actor contactActor() {
        SaveState st = save();
        String psid = secretId(playerSecret());
        String hsid = secretId(knowledgeService.secretsOf(hiddenActor()).get(0));
        Set<String> partyIds = new LinkedHashSet<>();
        if (st.getData().get("party") instanceof List<?> pl) for (Object o : pl) partyIds.add(String.valueOf(o));
        for (Actor a : actorRepo.findAll()) {
            if (a.getKind() != ActorKind.INDIVIDUAL || a.getControl() != Control.AI) continue;
            if (partyIds.contains(a.getId()) || viewBuilder.isRemoteActor(a)) continue;
            if (!knowledgeService.knownToPlayer(a, st)) continue;
            List<Map<String, Object>> own = knowledgeService.secretsOf(a);
            if (own.isEmpty()) continue;
            Set<String> auth = knowledgeService.authorizedSecretIds(a.getId(), st);
            if (auth.contains(psid) || auth.contains(hsid)) continue;
            if (auth.contains(secretId(own.get(0)))) return a;
        }
        throw new IllegalStateException("缺少合适的非队伍接触角色");
    }

    @Test
    void subjectMemoryTitleUsesObserverDisplayNameWithoutLeakingTrueName() {
        SaveState st = save();
        Actor observer = contactActor();
        Actor hidden = hiddenActor();
        String id = "m_sec_" + Long.toString(System.nanoTime(), 36);
        if (id.length() > 16) id = id.substring(0, 16);
        Memory memory = Memory.builder().id(id).actorId(observer.getId()).eventId("")
                .note("有人提到一个需要核实的线索").emotion("平静").salience(0.8)
                .day(1).hour(9).minute(0).important(false)
                .subjectIds("," + hidden.getId() + ",").build();
        memoryRepo.save(memory);
        try {
            String expected = knowledgeService.displayNameFor(observer.getId(), hidden);
            CharacterMemorySlice slice = memoryViewBuilder.buildMemorySlice(st, observer, "", hidden.getId());
            assertEquals(expected, slice.subjectName(), "专项记忆标题必须使用观察者视角称呼");
            assertNotEquals(hidden.getName(), slice.subjectName());
            Map<String, Object> view = viewBuilder.buildView(st, observer, null, true, slice);
            assertEquals(expected, view.get("subjectMemoryName"));
            String prompt = characterInputBuilder.buildInput(st, observer, view, "你怎么看这件事", null);
            assertTrue(prompt.contains(expected));
            assertFalse(prompt.contains("【你关于「" + hidden.getName() + "」的相关记忆"),
                    "专项记忆标题不得泄露观察者未知的真名");
        } finally {
            memoryRepo.deleteById(id);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void nearbyHiddenActorAppearsUnderPublicAliasInPeopleLists() {
        SaveState st = save();
        Actor hidden = hiddenActor();
        Actor player = player();
        SaveStateData data = SaveStateData.of(st);
        Map<String, Object> oldLocations = new LinkedHashMap<>(data.actorLocations());
        String oldLocation = data.location();
        String nearbyLocation = "测试地点·同一条街";
        data.location(nearbyLocation);
        Map<String, Object> nextLocations = new LinkedHashMap<>(oldLocations);
        nextLocations.put(hidden.getId(), Map.of("location", nearbyLocation));
        data.actorLocations(nextLocations);
        saveRepo.save(st);
        try {
            assertFalse(knowledgeService.knownToPlayer(hidden, st), "未识破真名");
            String publicAlias = knowledgeService.displayNameFor(player.getId(), hidden);
            assertNotEquals(hidden.getName(), publicAlias);

            List<Map<String, Object>> codexPeople =
                    (List<Map<String, Object>>) regionCodexService.playerCodex().get("people");
            assertTrue(codexPeople.stream().anyMatch(p -> publicAlias.equals(p.get("name"))));
            assertTrue(codexPeople.stream().noneMatch(p -> hidden.getName().equals(p.get("name"))));

            List<Map<String, Object>> factPeople =
                    (List<Map<String, Object>>) playerQueryService.facts().get("people");
            assertTrue(factPeople.stream().anyMatch(p -> publicAlias.equals(p.get("name"))));
            assertTrue(factPeople.stream().noneMatch(p -> hidden.getName().equals(p.get("name"))));
        } finally {
            data.location(oldLocation);
            data.actorLocations(oldLocations);
            saveRepo.save(st);
        }
    }

    @Test
    void structuredCharacterFilesAreLoadedAndImpressionsGenerated() throws Exception {
        SaveState st = save();
        Actor hidden = hiddenActor();
        Actor informant = contactActor();
        Actor ally = localAlly();
        Map<String, Object> hiddenSecret = knowledgeService.secretsOf(hidden).get(0);
        Map<String, Object> pSecret = playerSecret();

        assertTrue(hidden.getData().get("agenda") instanceof Map<?, ?>, "AI 角色应加载自己的主线 agenda");
        assertFalse(player().getData().containsKey("agenda"), "人类控制的主角不配置自动 agenda");
        Map<String, Object> pub = knowledgeService.publicInfo(hidden);
        assertNotEquals(hidden.getName(), pub.get("publicName"));
        assertNotNull(pub.get("role"));
        Map<String, Object> sec = knowledgeService.secretInfo(hidden);
        assertEquals(hidden.getName(), sec.get("trueName"));
        assertTrue(String.valueOf(sec.get("trueIdentity")).length() >= 2);
        assertTrue(knowledgeService.knowsSecret(hidden.getId(), secretId(hiddenSecret), st));
        assertFalse(knowledgeService.knowsSecret(informant.getId(), secretId(hiddenSecret), st));
        assertTrue(knowledgeService.knowsSecret(ally.getId(), secretId(pSecret), st));
        assertFalse(knowledgeService.knowsSecret(informant.getId(), secretId(pSecret), st));

        Map<String, Object> allyOnPlayer = knowledgeService.impressionFor(ally.getId(), st.getPlayerId());
        assertEquals(playerTrueName(), allyOnPlayer.get("knownAs"));
        assertEquals(true, allyOnPlayer.get("knowsIdentity"));
        assertNotNull(allyOnPlayer.get("attitude"));

        Path hiddenDir = Path.of(scenariosDir, "timecop_1924", "characters", hidden.getId());
        assertTrue(Files.exists(hiddenDir.resolve("public.json")));
        assertTrue(Files.exists(hiddenDir.resolve("secret.json")));
        assertTrue(Files.exists(hiddenDir.resolve("relations.jsonl")));
        assertFalse(Files.exists(hiddenDir.resolve("impressions.json")), "派生的 impressions 不再写回静态角色目录");
        assertFalse(Files.exists(hiddenDir.resolve("card.json")));
        assertFalse(knowledgeService.impressionsOf(hidden.getId(), save()).isEmpty());
    }

    private void assertNoUnauthorizedSecretLeak(String text, Actor observer, SaveState st) {
        Set<String> auth = knowledgeService.authorizedSecretIds(observer.getId(), st);
        for (Map<String, Object> sec : knowledgeService.allSecretDescriptors()) {
            String sid = secretId(sec);
            if (observer.getId().equals(String.valueOf(sec.get("ownerId"))) || auth.contains(sid)) continue;
            for (String kw : KnowledgeValidator.keywordsOf(sec)) {
                if (kw.length() >= 2) assertFalse(text.contains(kw), "不应出现未授权秘密「" + sid + "」关键词：" + kw);
            }
        }
        for (Actor other : actorRepo.findAll()) {
            if (other.getKind() != ActorKind.INDIVIDUAL || other.getId().equals(observer.getId())) continue;
            String pub = String.valueOf(knowledgeService.publicInfo(other).get("publicName"));
            if (other.getName().equals(pub)) continue;
            List<Map<String, Object>> secs = knowledgeService.secretsOf(other);
            if (secs.isEmpty()) continue;
            boolean knowsAny = secs.stream().anyMatch(s -> auth.contains(secretId(s)));
            if (!knowsAny) assertFalse(text.contains(other.getName()), "不应出现未识破角色真名：" + other.getName());
        }
    }

    @Test
    void characterViewOnlyContainsOwnSecretsAndObservablePublicInfo() {
        SaveState st = save();
        Actor ally = localAlly();
        Actor informant = contactActor();
        Actor hidden = hiddenActor();
        Actor player = player();
        ArrayNode emptyFacts = om.createArrayNode();
        Map<String, Object> pSecret = playerSecret();
        String pTrueName = playerTrueName();
        String pPublicName = playerPublicName();

        Map<String, Object> contactView = viewBuilder.buildView(st, informant);
        String contactInput = characterInputBuilder.buildInput(st, informant, contactView, "你怎么看？", emptyFacts);
        Map<String, Object> informantOwnSecret = knowledgeService.secretsOf(informant).get(0);
        assertTrue(contactInput.contains(secretId(informantOwnSecret)), "角色应知道自己的秘密 id");
        Object seenPlayer = knowledgeService.impressionFor(informant.getId(), player.getId()).get("knownAs");
        assertTrue(contactInput.contains(String.valueOf(seenPlayer)), "对主角的称呼来自初始印象");
        assertNoUnauthorizedSecretLeak(contactInput, informant, st);
        if (!pTrueName.equals(pPublicName)) assertFalse(contactInput.contains(pTrueName), "不该知道主角真名");
        String contactViewText = String.valueOf(contactView);
        assertFalse(contactViewText.contains(secretId(pSecret)));
        assertFalse(contactViewText.contains(secretId(knowledgeService.secretsOf(hidden).get(0))));

        Map<String, Object> allyView = viewBuilder.buildView(st, ally);
        String allyInput = characterInputBuilder.buildInput(st, ally, allyView, "你怎么看？", emptyFacts);
        assertTrue(allyInput.contains(pTrueName), "授权队友知道主角真实身份");
        assertTrue(allyInput.contains(secretId(pSecret)), "授权队友看到主角秘密 id");
        List<Map<String, Object>> allyKnown = (List<Map<String, Object>>) allyView.get("knownOtherSecrets");
        Map<String, Object> pKnown = allyKnown.stream()
                .filter(k -> secretId(pSecret).equals(k.get("secretId"))).findFirst().orElseThrow();
        assertEquals("knownBy", pKnown.get("source"));
        assertEquals(0, ((Number) pKnown.get("learnedTurn")).intValue());
        assertNotNull(pKnown.get("how"));
        assertTrue(allyInput.contains("来源：") && allyInput.contains("初始知情"));
        assertNoUnauthorizedSecretLeak(allyInput, ally, st);

        Map<String, Object> hiddenView = viewBuilder.buildView(st, hidden);
        String hiddenInput = characterInputBuilder.buildInput(st, hidden, hiddenView, "你是谁？", emptyFacts);
        Map<String, Object> hiddenSecret = knowledgeService.secretsOf(hidden).get(0);
        assertTrue(hiddenInput.contains(firstKeyword(hiddenSecret)), "隐藏角色知道自己的秘密");
        String seenByHidden = knowledgeService.displayNameFor(hidden.getId(), player);
        if (!seenByHidden.isBlank()) assertTrue(hiddenInput.contains(seenByHidden), "能看到主角公开称呼");
        assertNoUnauthorizedSecretLeak(hiddenInput, hidden, st);
        if (!pTrueName.equals(pPublicName)) assertFalse(hiddenInput.contains(pTrueName));
        Set<?> onScene = (Set<?>) new LinkedHashSet<>((List<?>) contactView.get("onSceneIds"));
        assertTrue(onScene.contains(player.getId()));
        assertTrue(((List<?>) contactView.get("visibleActors")).stream()
                .anyMatch(o -> player.getId().equals(((Map<?, ?>) o).get("id"))));
    }

    @Test
    void factsInCharacterPromptUseObserverFacingNames() {
        SaveState st = save();
        Actor ally = localAlly();
        Actor informant = contactActor();
        Actor hidden = hiddenActor();
        Actor player = player();
        String pTrueName = playerTrueName();
        Map<String, Object> fact = new LinkedHashMap<>();
        fact.put("actor", player.getId());
        // 模拟事实层规范化后的真名；文本里还夹带未识破角色的真名
        fact.put("name", pTrueName);
        fact.put("did", "整理关于" + hidden.getName() + "的线索");
        fact.put("result", "线索收好");
        fact.put("visible", "full");
        ArrayNode facts = om.createArrayNode();
        facts.add(om.valueToTree(fact));

        Map<String, Object> contactView = viewBuilder.buildView(st, informant, facts);
        String contactInput = characterInputBuilder.buildInput(st, informant, contactView, "你怎么看？", facts);
        assertNoUnauthorizedSecretLeak(contactInput, informant, st);
        assertTrue(contactInput.contains(String.valueOf(knowledgeService.displayNameFor(informant.getId(), player))));
        assertFalse(contactInput.contains(pTrueName));
        assertFalse(contactInput.contains(hidden.getName()));

        Map<String, Object> allyView = viewBuilder.buildView(st, ally, facts);
        String allyInput = characterInputBuilder.buildInput(st, ally, allyView, "你怎么看？", facts);
        assertTrue(allyInput.contains(pTrueName), "授权队友可以看到主角真名");
        assertFalse(allyInput.contains(hidden.getName()), "队友也不能从事实文本里看到未识破角色真名");
    }

    @Test
    void awayPartyMemberIsNotShownAsOnSceneOrOutsiderContact() {
        SaveState st = save();
        Actor ally = localAlly();
        Actor informant = contactActor();
        Actor player = player();
        Map<String, Object> pst = new LinkedHashMap<>();
        pst.put(ally.getName(), Map.of("mode", "away", "where", "guarding another street"));
        st.getData().put("partyStatus", pst);
        try {
            Map<String, Object> fact = new LinkedHashMap<>();
            fact.put("actor", ally.getId());
            fact.put("name", ally.getName());
            fact.put("did", "sent a remote report");
            fact.put("result", "still watching");
            fact.put("visible", "full");
            ArrayNode facts = om.createArrayNode();
            facts.add(om.valueToTree(fact));

            Map<String, Object> outsiderView = viewBuilder.buildView(st, informant, facts);
            assertFalse(((List<?>) outsiderView.get("onSceneIds")).contains(ally.getId()),
                    "away 队友不应被事实带入 outsider 的在场名单");
            assertFalse(((List<?>) outsiderView.get("visibleActors")).stream()
                    .anyMatch(o -> ally.getId().equals(((Map<?, ?>) o).get("id"))));
            assertTrue(((List<?>) outsiderView.get("remoteContacts")).isEmpty(),
                    "外部角色不应看到主角队伍的远程通讯对象");
            assertTrue(((List<?>) outsiderView.get("onSceneIds")).contains(player.getId()));

            Map<String, Object> allyView = viewBuilder.buildView(st, ally, facts);
            assertTrue(((List<?>) allyView.get("remoteContacts")).stream()
                    .anyMatch(o -> "remote".equals(((Map<?, ?>) o).get("mode"))), "队友仍可看到远程角色");
        } finally {
            st.getData().remove("partyStatus");
        }
    }

    @Test
    void eventSummaryFilteringKeepsOnlyObserverRelatedClauses() {
        Actor ally = localAlly();
        Actor informant = contactActor();
        Actor hidden = hiddenActor();
        String summary = "主角独自前往站台；" + ally.getName() + "在车行盯守，包车未动；阿栎通过腕表回报读数；"
                + informant.getName() + "在报摊收钱。";
        String allySummary = knowledgeService.relevantSummaryFor(ally.getId(), summary);
        assertTrue(allySummary.contains(ally.getName()));
        assertTrue(allySummary.contains("包车未动"));
        assertFalse(allySummary.contains("站台"));
        assertFalse(allySummary.contains("腕表"));
        assertFalse(allySummary.contains(informant.getName()));

        String informantSummary = knowledgeService.relevantSummaryFor(informant.getId(), summary);
        assertTrue(informantSummary.contains(informant.getName()));
        assertTrue(informantSummary.contains("收钱"));
        assertFalse(informantSummary.contains("站台"));
        assertFalse(informantSummary.contains("腕表"));
        assertFalse(informantSummary.contains(ally.getName()));

        String publicName = String.valueOf(knowledgeService.publicInfo(hidden).get("publicName"));
        String hiddenSummary = knowledgeService.relevantSummaryFor(hidden.getId(),
                "主角与" + publicName + "交谈；" + ally.getName() + "在车行盯守。");
        assertTrue(hiddenSummary.contains(publicName));
        assertFalse(hiddenSummary.contains(ally.getName()));
        assertTrue(knowledgeService.relevantSummaryFor(informant.getId(), "无关的人在做无关的事。").isEmpty());

        // 有关本人的分句不能被逗号切碎；同时仍要剥离同一句里以其他角色开头的远程/支线子句
        String full = "武僧在报摊前压低声音，出钱打听红围巾女人与拎皮箱洋人的去向。";
        String fullOut = knowledgeService.relevantSummaryFor(ally.getId(), full);
        // 盟友对白围巾/皮箱没有直接名字 token 时也不应误伤；用 informant 自己的分句验证完整保留
        String own = "记者在报摊前向" + informant.getName() + "低声问话，出钱打听红围巾女人与拎皮箱洋人的去向";
        String ownOut = knowledgeService.relevantSummaryFor(informant.getId(), own);
        assertTrue(ownOut.contains("低声问话"));
        assertTrue(ownOut.contains("出钱打听红围巾女人与拎皮箱洋人的去向"), "有关本人的分句不应被逗号截断");

        String merged = informant.getName() + "把消息说完后守着摊子看街口，周铎回报包车未动，阿栎复核黑车读数。";
        String mergedOut = knowledgeService.relevantSummaryFor(informant.getId(), merged);
        assertTrue(mergedOut.contains(informant.getName()));
        assertTrue(mergedOut.contains("看街口"));
        assertFalse(mergedOut.contains("周铎回报"));
        assertFalse(mergedOut.contains("阿栎复核"));
        assertFalse(fullOut.contains("周铎"));
    }

    @Test
    void offSceneObserverGetsNoLocationFactsOrRemoteContacts() {
        SaveState st = save();
        Actor informant = contactActor();
        Map<String, Object> fact = new LinkedHashMap<>();
        fact.put("actor", player().getId());
        fact.put("name", playerTrueName());
        fact.put("did", "本回合只发生在现场的暗号");
        fact.put("result", "只有现场知道的结果");
        fact.put("visible", "full");
        ArrayNode facts = om.createArrayNode();
        facts.add(om.valueToTree(fact));

        Map<String, Object> offView = viewBuilder.buildView(st, informant, facts, false);
        assertEquals(false, offView.get("observerOnScene"));
        assertTrue(((List<?>) offView.get("visibleActors")).isEmpty());
        assertTrue(((List<?>) offView.get("onSceneIds")).isEmpty());
        assertTrue(((List<?>) offView.get("remoteContacts")).isEmpty());
        String marker = "本回合行动标记XYZ";
        String offPrompt = characterInputBuilder.buildInput(st, informant, offView, marker, facts);
        assertTrue(offPrompt.contains("不在现场"));
        String seenName = String.valueOf(knowledgeService.displayNameFor(informant.getId(), player()));
        assertTrue(offPrompt.contains("无法得知" + seenName + "的行动与现场事实"));
        assertFalse(offPrompt.contains(marker));
        assertFalse(offPrompt.contains("只有现场知道的结果"));
        assertFalse(offPrompt.contains("本回合只发生在现场的暗号"));

        Map<String, Object> onView = viewBuilder.buildView(st, informant, facts, true);
        assertEquals(true, onView.get("observerOnScene"));
        String onPrompt = characterInputBuilder.buildInput(st, informant, onView, marker, facts);
        assertTrue(onPrompt.contains(marker));
        assertTrue(onPrompt.contains("【本回合" + seenName + "的行动】" + marker));
        assertTrue(onPrompt.contains("只有现场知道的结果"));
        assertFalse(onPrompt.contains("【当前场面】"), "不应把面向玩家的第二人称叙事整段塞给角色 Agent");
        assertFalse(onPrompt.contains("【不在现场、只能通讯联络的角色】"));
    }

    @Test
    void factsAreFilteredByPerceivedByAndPlayerViewUsesSamePipeline() throws Exception {
        SaveState st = save();
        Actor player = player();
        Actor ally = localAlly();
        Actor informant = contactActor();
        Actor hidden = hiddenActor();
        Map<String, Object> fPrivate = new LinkedHashMap<>();
        fPrivate.put("actor", player.getId());
        fPrivate.put("name", playerTrueName());
        fPrivate.put("did", "PLAYER_PRIVATE_NOTE");
        fPrivate.put("result", "PRIVATE_DEDUCTION");
        fPrivate.put("visible", "full");
        fPrivate.put("perceived_by", List.of(player.getId()));
        Map<String, Object> fShared = new LinkedHashMap<>();
        fShared.put("actor", player.getId());
        fShared.put("name", playerTrueName());
        fShared.put("did", "SHARED_OBSERVABLE");
        fShared.put("result", "PUBLIC_RESULT");
        fShared.put("visible", "full");
        fShared.put("perceived_by", List.of(player.getId(), informant.getId()));
        Map<String, Object> fHiddenNpc = new LinkedHashMap<>();
        fHiddenNpc.put("actor", hidden.getId());
        fHiddenNpc.put("name", hidden.getName());
        fHiddenNpc.put("did", "HIDDEN_NPC_ACT");
        fHiddenNpc.put("result", "HIDDEN_NPC_KNOWS");
        fHiddenNpc.put("visible", "hidden");
        fHiddenNpc.put("perceived_by", List.of(hidden.getId()));
        Map<String, Object> fAllyHidden = new LinkedHashMap<>();
        fAllyHidden.put("actor", hidden.getId());
        fAllyHidden.put("name", hidden.getName());
        fAllyHidden.put("did", "ALLY_ONLY_HIDDEN");
        fAllyHidden.put("result", "ALLY_SEES_DARK");
        fAllyHidden.put("visible", "hidden");
        fAllyHidden.put("perceived_by", List.of(hidden.getId(), ally.getId()));
        ArrayNode facts = om.createArrayNode();
        for (Map<String, Object> f : List.of(fPrivate, fShared, fHiddenNpc, fAllyHidden)) facts.add(om.valueToTree(f));

        // 接触角色只看到自己感知到的 shared fact；看不到玩家私人笔记、NPC 暗处行动
        String contactPrompt = characterInputBuilder.buildInput(st, informant, viewBuilder.buildView(st, informant, facts, true),
                "玩家行动", facts);
        assertTrue(contactPrompt.contains("SHARED_OBSERVABLE"));
        assertTrue(contactPrompt.contains("PUBLIC_RESULT"));
        assertFalse(contactPrompt.contains("PLAYER_PRIVATE_NOTE"));
        assertFalse(contactPrompt.contains("PRIVATE_DEDUCTION"));
        assertFalse(contactPrompt.contains("HIDDEN_NPC_ACT"));
        assertFalse(contactPrompt.contains("ALLY_ONLY_HIDDEN"));

        // 队友看不到玩家私人笔记，但能看到包含自己的隐藏 fact（未识破角色真名仍会被遮罩）
        String allyPrompt = characterInputBuilder.buildInput(st, ally, viewBuilder.buildView(st, ally, facts, true),
                "玩家行动", facts);
        assertFalse(allyPrompt.contains("PLAYER_PRIVATE_NOTE"));
        assertFalse(allyPrompt.contains("PRIVATE_DEDUCTION"));
        assertTrue(allyPrompt.contains("ALLY_ONLY_HIDDEN"));
        assertTrue(allyPrompt.contains("ALLY_SEES_DARK"));
        assertFalse(allyPrompt.contains("HIDDEN_NPC_ACT"));
        assertFalse(allyPrompt.contains(hidden.getName()), "隐藏 fact 里的未识破真名也要遮罩");

        // 隐藏角色本人能看到自己的 hidden fact，但看不到玩家私人笔记/未感知的 shared fact
        String hiddenPrompt = characterInputBuilder.buildInput(st, hidden, viewBuilder.buildView(st, hidden, facts, true),
                "玩家行动", facts);
        assertTrue(hiddenPrompt.contains("HIDDEN_NPC_ACT"));
        assertTrue(hiddenPrompt.contains("ALLY_ONLY_HIDDEN"));
        assertFalse(hiddenPrompt.contains("PLAYER_PRIVATE_NOTE"));
        assertFalse(hiddenPrompt.contains("SHARED_OBSERVABLE"));
        assertFalse(hiddenPrompt.contains("PUBLIC_RESULT"));

        // 玩家也只是普通观察者：用同一套 CharacterViewBuilder 得到自己的切片和感知事实
        Map<String, Object> playerView = viewBuilder.buildView(st, player, facts, true);
        assertEquals(true, playerView.get("observerOnScene"));
        String playerPrompt = characterInputBuilder.buildInput(st, player, playerView, "玩家行动", facts);
        assertTrue(playerPrompt.contains("PLAYER_PRIVATE_NOTE"));
        assertTrue(playerPrompt.contains("PRIVATE_DEDUCTION"));
        assertTrue(playerPrompt.contains("SHARED_OBSERVABLE"));
        assertFalse(playerPrompt.contains("HIDDEN_NPC_ACT"));
        assertFalse(playerPrompt.contains("ALLY_ONLY_HIDDEN"));
        assertTrue(playerPrompt.contains(String.valueOf(playerSecret().get("id"))));

        // 叙事层同样以“玩家感知到的 facts”为准
        Map<String, Object> factOut = new LinkedHashMap<>();
        factOut.put("facts", facts);
        String narrInput = contextBuilder.buildNarrativeInput(st, om.valueToTree(factOut), "玩家行动");
        assertTrue(narrInput.contains("PLAYER_PRIVATE_NOTE"));
        assertTrue(narrInput.contains("SHARED_OBSERVABLE"));
        assertFalse(narrInput.contains("HIDDEN_NPC_ACT"));
        assertFalse(narrInput.contains("ALLY_ONLY_HIDDEN"));
    }

    @Test
    void recorderInputDoesNotListUnrevealedHiddenCharacterNames() throws Exception {
        SaveState st = save();
        Actor ally = localAlly();
        Actor informant = contactActor();
        String stateInput = contextBuilder.buildStateInput(st, "主角在站前观察。", "看看四周");
        assertTrue(stateInput.contains(ally.getName()));
        assertTrue(stateInput.contains(informant.getName()));
        for (Actor a : actorRepo.findAll()) {
            if (a.getKind() == ActorKind.INDIVIDUAL && a.getControl() == Control.AI && !knowledgeService.knownToPlayer(a, st)) {
                assertFalse(stateInput.contains(a.getName()), "未识破角色真名不应直接列给记录员：" + a.getName());
            }
        }
    }

    @Test
    void catalogUsesPublicNicknameForUnrevealedCharacters() {
        String catalog = knowledgeBase.docCatalog();
        for (Actor a : actorRepo.findAll()) {
            if (a.getKind() != ActorKind.INDIVIDUAL || knowledgeService.knownToPlayer(a, save())) continue;
            String pub = String.valueOf(knowledgeService.publicInfo(a).get("publicName"));
            if (a.getName().equals(pub)) continue;
            assertFalse(catalog.contains("- 角色:" + a.getId() + " — " + a.getName()));
            assertTrue(catalog.contains("- 角色:" + a.getId() + " — " + pub));
        }
        assertTrue(catalog.contains("未识破"));
    }

    @Test
    void gmFactsContextNoLongerContainsMixedCharacterKnowledgeOrSecrets() throws Exception {
        SaveState st = save();
        Actor informant = contactActor();
        String ctx = contextBuilder.build(st, "look around");
        assertFalse(ctx.contains("【角色知识"));
        String belief = knowledgeService.visibleBeliefs(informant.getId()).get(0).getText();
        assertFalse(ctx.contains(belief), "GM 上下文不应混入角色的个人信念");
        String secretText = String.valueOf(knowledgeService.secretsOf(informant).get(0).get("text"));
        assertFalse(ctx.contains(secretText), "GM 上下文不应带出角色秘密原文");
        assertTrue(ctx.contains(playerTrueName() + "的档案】"));
    }

    @Test
    void obfuscatedSecretMentionsAreBlockedByNormalizedMatchAndSanitizedFromDynamicText() {
        SaveState st = save();
        Actor informant = contactActor();
        Actor hidden = hiddenActor();
        Actor ally = localAlly();
        Map<String, Object> hiddenSecret = knowledgeService.secretsOf(hidden).get(0);
        String kw = firstKeyword(hiddenSecret);
        String zeroWidth = obfuscateWithZeroWidth(kw);
        String spaced = spacedChars(kw);

        assertFalse(knowledgeValidator.checkAgentOutput(st, informant, "我听说他是" + zeroWidth + "的人。").isEmpty(),
                "零宽字符拆字绕过应被归一化匹配拦截");
        assertFalse(knowledgeValidator.checkAgentOutput(st, informant, "我听说他是" + spaced + "的人。").isEmpty(),
                "空格拆字绕过应被归一化匹配拦截");
        assertFalse(knowledgeValidator.checkPromptLeak(st, informant, "关系记录：" + zeroWidth).isEmpty(),
                "生成前 prompt 检测也应识别拆字泄露");
        assertTrue(knowledgeValidator.checkAgentOutput(st, informant, "我承认：" + zeroWidth + "。",
                        Set.of(secretId(hiddenSecret))).isEmpty(), "临时授权后同一关键词应放行");
        assertTrue(knowledgeValidator.checkSecretLearning(st, ally.getId(), secretId(hiddenSecret),
                "她自称" + zeroWidth + "的人").isEmpty(), "拆字证据也应能支持秘密学习校验");

        String cleaned = knowledgeValidator.sanitizeForObserver(st, informant, "他提到" + spaced + "和" + kw);
        assertFalse(KnowledgeValidator.normalizedForLeakMatch(cleaned)
                .contains(KnowledgeValidator.normalizedForLeakMatch(kw)), "清理应去掉拆字变体");

        // 动态视图：注入带拆字秘密的关系文本，CharacterViewBuilder 应清理后再拼进 prompt
        Map<String, Object> rel = new LinkedHashMap<>();
        rel.put("source", "runtime");
        rel.put("observer", informant.getId());
        rel.put("subject", hidden.getId());
        rel.put("topic", "about_other");
        rel.put("how", "他低声提到" + spaced + "这个词");
        rel.put("confidence", "suspected");
        try {
            knowledgeService.appendRelation(informant, rel, 1);
            SaveState st2 = save();
            Actor informantReloaded = actorRepo.findById(informant.getId()).orElseThrow();
            Map<String, Object> view = viewBuilder.buildView(st2, informantReloaded);
            String input = characterInputBuilder.buildInput(st2, informantReloaded, view, "你怎么看？", om.createArrayNode());
            assertFalse(KnowledgeValidator.normalizedForLeakMatch(input)
                    .contains(KnowledgeValidator.normalizedForLeakMatch(kw)), "动态文本清理应去掉拆字未授权秘密");
            assertNoUnauthorizedSecretLeak(input, informantReloaded, st2);
        } finally {
            actorRepo.findById(informant.getId()).ifPresent(a -> knowledgeService.restoreInitialRelations(a));
        }
    }

    @Test
    void knowledgeValidatorBlocksUnauthorizedSecretsAndAcceptsAuthorizedOnes() {
        SaveState st = save();
        Actor ally = localAlly();
        Actor informant = contactActor();
        Actor hidden = hiddenActor();
        Actor player = player();

        Map<String, Object> informantSecret = knowledgeService.secretsOf(informant).get(0);
        String informantKw = firstKeyword(informantSecret);
        assertTrue(knowledgeValidator.checkAgentOutput(st, informant, "我承认：" + informantKw + "。").isEmpty(),
                "自己的秘密可以引用");
        List<String> allyLeakInformant = knowledgeValidator.checkAgentOutput(st, ally, "听说那人是个" + informantKw + "。");
        assertFalse(allyLeakInformant.isEmpty(), "未授权角色不能替别人说出秘密");

        Map<String, Object> pSecret = playerSecret();
        String pKw = firstKeyword(pSecret);
        String pTrueName = playerTrueName();
        String pPublicName = playerPublicName();
        if (!pTrueName.equals(pPublicName)) {
            List<String> informantLeakPlayer = knowledgeValidator.checkAgentOutput(st, informant, pTrueName + "其实是" + pKw + "的人。");
            assertFalse(informantLeakPlayer.isEmpty());
        }
        assertTrue(knowledgeValidator.checkAgentOutput(st, ally, "我是" + pKw + "的人。").isEmpty(), "授权知情者可以引用主角秘密");
        assertTrue(knowledgeValidator.checkAgentOutput(st, informant, pKw + "的人？我嘴严。", Set.of(secretId(pSecret))).isEmpty(),
                "仅本回合临时授权（如刚被告知秘密）时可放行");

        Map<String, Object> hiddenSecret = knowledgeService.secretsOf(hidden).get(0);
        String hiddenKw = firstKeyword(hiddenSecret);
        assertFalse(knowledgeValidator.checkAgentOutput(st, informant, hidden.getName() + "是" + hiddenKw + "的人。").isEmpty());

        // 关系变化的 how 证据支撑
        String evidence = "主角承认擅自离队，并把盯车路线交给搭档，两人重新分工盯车。";
        assertTrue(knowledgeValidator.evidenceSupports("搭档承认擅自离队，并把盯车路线交给我，我们重新分工", evidence));
        assertTrue(knowledgeValidator.evidenceSupports("两人和好", "两人终于和好了"));
        assertFalse(knowledgeValidator.evidenceSupports("完全无关的凭空编造内容", evidence));

        // 秘密学习必须有证据、不能是自己的秘密、不能重复学习
        assertTrue(knowledgeValidator.checkSecretLearning(st, ally.getId(), secretId(hiddenSecret), "她自称是" + hiddenKw + "的人").isEmpty());
        assertFalse(knowledgeValidator.checkSecretLearning(st, ally.getId(), secretId(hiddenSecret), "她什么也没说").isEmpty());
        assertFalse(knowledgeValidator.checkSecretLearning(st, ally.getId(), secretId(pSecret), "我是" + pKw + "的人").isEmpty(),
                "已经知道或自己的秘密不能再学习");
        assertFalse(knowledgeValidator.checkSecretLearning(st, player.getId(), secretId(pSecret), pKw).isEmpty());
    }
}
