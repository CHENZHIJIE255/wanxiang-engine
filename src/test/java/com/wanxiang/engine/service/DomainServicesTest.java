package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.arc.Arc;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.domain.event.Event;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.domain.content.Template;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.store.ArcStore;
import com.wanxiang.engine.service.store.ScenarioContentStore;
import com.wanxiang.engine.service.store.EventStore;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.knowledge.ObserverTextSanitizer;
import com.wanxiang.engine.service.read.DefaultActorReader;
import com.wanxiang.engine.service.turn.FactValidator;
import com.wanxiang.engine.service.turn.TurnStateApplier;
import com.wanxiang.engine.service.state.ActorData;
import com.wanxiang.engine.service.state.SaveStateData;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DomainServicesTest {

    private static final String PLAYER = "p_hero";
    private static final String ARC = "arc_test";

    private final ObjectMapper om = new ObjectMapper();

    private Actor actor(String id, String name, String... aliases) {
        Map<String, Object> data = new HashMap<>();
        if (aliases.length > 0) data.put("aliases", List.of(aliases));
        return Actor.builder().id(id).name(name).kind(ActorKind.INDIVIDUAL).control(Control.AI)
                .templates(new ArrayList<>()).data(data).build();
    }

    private com.wanxiang.engine.service.read.ActorReader actorReader(Actor... actors) {
        ActorStore repo = mock(ActorStore.class);
        for (Actor a : actors) {
            when(repo.findById(a.getId())).thenReturn(Optional.of(a));
            if (a.getName() != null) when(repo.findByName(a.getName())).thenReturn(Optional.of(a));
            for (String alias : com.wanxiang.engine.service.state.ActorData.of(a).aliases()) {
                when(repo.findByName(alias)).thenReturn(Optional.of(a));
            }
        }
        when(repo.findAll()).thenReturn(java.util.Arrays.asList(actors));
        return new DefaultActorReader(repo);
    }

    private SaveState save() {
        Map<String, Object> data = new HashMap<>();
        data.put("activeArc", ARC);
        data.put("turnNo", 0);
        data.put("threatProgress", new LinkedHashMap<String, Object>());
        data.put("threatNotices", new ArrayList<String>());
        data.put("npcStatus", new LinkedHashMap<String, Object>());
        data.put("partyStatus", new LinkedHashMap<String, Object>());
        return SaveState.builder().slot("test").day(1).hour(8).minute(0)
                .locationId("loc_test").playerId(PLAYER).data(data).build();
    }

    // ================= party_state =================

    @Test void partyWhereWithNormalizedToWith() {
        String[] r = PartyStateService.normalizePartyState("away", "with");
        assertEquals("with", r[0]);
        assertEquals("", r[1]);
    }

    @Test void partyWherePrefixCleaned() {
        String[] r = PartyStateService.normalizePartyState("", "with (guiding)");
        assertEquals("with", r[0]);
        assertEquals("guiding", r[1]);
    }

    @Test void partyWhereLeftNormalizedToGone() {
        String[] r = PartyStateService.normalizePartyState("away", "left (sent home)");
        assertEquals("gone", r[0]);
        assertEquals("sent home", r[1]);
    }

    @Test void partyRemoteWherePrefixCleaned() {
        String[] r = PartyStateService.normalizePartyState("remote", "remote (radio online)");
        assertEquals("remote", r[0]);
        assertEquals("radio online", r[1]);
    }

    @Test void applyPartyStatusCanonicalizesAndIgnoresUnknown() throws Exception {
        Actor ally = actor("c_ally", "Ally");
        Actor remote = actor("c_remote", "Remote");
        ally.getData().put("transient", true);
        remote.getData().put("transient", true);
        Actor allyWithAlias = actor("c_ally", "Ally", "AllyAlias");
        allyWithAlias.getData().put("transient", true);
        Actor remoteWithAlias = actor("c_remote", "Remote");
        remoteWithAlias.getData().put("transient", true);
        PartyStateService svc = new PartyStateService(actorReader(allyWithAlias, remoteWithAlias));

        SaveState st = save();
        svc.applyPartyStatus(st, om.readTree(
                "{\"AllyAlias\":{\"mode\":\"away\",\"where\":\"watching\"},\"Unknown\":{\"mode\":\"with\"},\"Remote\":{\"mode\":\"remote\",\"where\":\"radio\"}}"));
        Map<?, ?> pst = (Map<?, ?>) st.getData().get("partyStatus");
        assertTrue(pst.containsKey("Ally"));
        assertFalse(pst.containsKey("Unknown"));
        assertTrue(pst.containsKey("Remote"));
        assertEquals("away", ((Map<?, ?>) pst.get("Ally")).get("mode"));
        assertEquals("watching", ((Map<?, ?>) pst.get("Ally")).get("where"));
        assertEquals("remote", ((Map<?, ?>) pst.get("Remote")).get("mode"));
    }

    @Test void applyPartyStatusIgnoresPlayerActor() throws Exception {
        Actor hero = actor(PLAYER, "Hero");
        PartyStateService svc = new PartyStateService(actorReader(hero));
        SaveState st = save();
        svc.applyPartyStatus(st, om.readTree("{\"Hero\":{\"mode\":\"remote\",\"where\":\"somewhere\"}}"));
        Map<?, ?> pst = (Map<?, ?>) st.getData().get("partyStatus");
        assertFalse(pst.containsKey("Hero"));
    }

    @Test void applyPartyStatusGoneRemovesEntry() throws Exception {
        Actor ally = actor("c_ally", "Ally");
        ally.getData().put("transient", true);
        PartyStateService svc = new PartyStateService(actorReader(ally));

        SaveState st = save();
        svc.applyPartyStatus(st, om.readTree("{\"Ally\":{\"mode\":\"away\",\"where\":\"watching\"}}"));
        svc.applyPartyStatus(st, om.readTree("{\"Ally\":{\"mode\":\"away\",\"where\":\"left (sent home)\"}}"));
        Map<?, ?> pst = (Map<?, ?>) st.getData().get("partyStatus");
        assertFalse(pst.containsKey("Ally"));
    }

    @Test void mergedPartyStatusOverlaysWithoutMutatingSave() throws Exception {
        Actor ally = actor("c_ally", "Ally");
        ally.getData().put("transient", true);
        PartyStateService svc = new PartyStateService(actorReader(ally));
        SaveState st = save();
        svc.applyPartyStatus(st, om.readTree("{\"Ally\":{\"mode\":\"away\",\"where\":\"watching\"}}"));

        Map<String, Object> merged = svc.mergedPartyStatus(st,
                om.readTree("{\"Ally\":{\"mode\":\"away\",\"where\":\"left (sent home)\"}}"));
        assertFalse(merged.containsKey("Ally"));
        Map<?, ?> stored = (Map<?, ?>) st.getData().get("partyStatus");
        assertTrue(stored.containsKey("Ally"));
        assertEquals("watching", ((Map<?, ?>) stored.get("Ally")).get("where"));
    }

    @Test void applyPartyStatusGoneKeepsPartyMemberAway() throws Exception {
        Actor ally = actor("c_ally", "Ally");
        PartyStateService svc = new PartyStateService(actorReader(ally));
        SaveState st = save();
        st.getData().put("party", new ArrayList<>(List.of("c_ally")));

        svc.applyPartyStatus(st, om.readTree("{\"Ally\":{\"mode\":\"away\",\"where\":\"left (sent home)\"}}"));
        Map<?, ?> pst = (Map<?, ?>) st.getData().get("partyStatus");
        assertTrue(pst.containsKey("Ally"));
        assertEquals("away", ((Map<?, ?>) pst.get("Ally")).get("mode"));
        assertEquals("sent home", ((Map<?, ?>) pst.get("Ally")).get("where"));
    }

    @Test void applyPartyStatusIgnoresNonPartyNonTransientActor() throws Exception {
        Actor suspect = actor("c_suspect", "Suspect");
        PartyStateService svc = new PartyStateService(actorReader(suspect));
        SaveState st = save();
        svc.applyPartyStatus(st, om.readTree("{\"Suspect\":{\"mode\":\"with\",\"where\":\"in carriage\"}}"));
        assertTrue(((Map<?, ?>) st.getData().get("partyStatus")).isEmpty());
    }

    @Test void remoteCharacterComesFromCardData() {
        Actor remote = actor("c_r", "Remote");
        remote.getData().put("remote", true);
        assertTrue(ActorData.of(remote).remote());
        assertFalse(ActorData.of(actor("c_n", "Normal")).remote());
    }

    // ================= npc_status =================

    private NpcStatusService npcService(List<Actor> store) {
        ActorStore repo = mock(ActorStore.class);
        when(repo.findByKind(ActorKind.INDIVIDUAL)).thenAnswer(inv -> new ArrayList<>(store));
        when(repo.findAll()).thenAnswer(inv -> new ArrayList<>(store));
        when(repo.findByName(anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            return store.stream().filter(a -> key.equals(a.getName())).findFirst();
        });
        return new NpcStatusService(new DefaultActorReader(repo));
    }

    @Test void normalizeNpcStatusVariants() {
        NpcStatusService svc = npcService(List.of());
        assertEquals("captured", svc.normalizeStatus("制服"));
        assertEquals("captured", svc.normalizeStatus("CAPTURED"));
        assertEquals("dead", svc.normalizeStatus("已死"));
        assertEquals("left", svc.normalizeStatus("离开了"));
        assertEquals("free", svc.normalizeStatus("释放"));
        assertNull(svc.normalizeStatus("发呆"));
    }

    @Test void applyNpcStatusCanonicalizesAndSkipsIllegal() throws Exception {
        Actor crow = actor("c_crow", "Crow", "Alias");
        NpcStatusService svc = npcService(List.of(crow));
        SaveState st = save();
        svc.applyNpcStatus(st, om.readTree("{\"Alias\":\"制服\",\"Wolf\":\"发呆\"}"), null);
        Map<?, ?> status = (Map<?, ?>) st.getData().get("npcStatus");
        assertEquals("captured", status.get("Crow"));
        assertFalse(status.containsKey("Wolf"));
    }

    @Test void autoDetectCapturesFromNarrationSentence() {
        Actor crow = actor("c_crow", "Crow");
        NpcStatusService svc = npcService(List.of(crow));
        SaveState st = save();
        svc.autoDetectCaptures(st, "Hero 制服 Crow。");
        Map<?, ?> status = (Map<?, ?>) st.getData().get("npcStatus");
        assertEquals("captured", status.get("Crow"));
    }

    @Test void autoDetectDoesNotCaptureFromAdjacentUnrelatedSentence() {
        Actor oscar = actor("c_oscar", "Oscar");
        NpcStatusService svc = npcService(List.of(oscar));
        SaveState st = save();
        svc.autoDetectCaptures(st, "Oscar stood by the stall。Hero 制服 the foreigner at once。");
        Map<?, ?> status = (Map<?, ?>) st.getData().get("npcStatus");
        assertFalse(status.containsKey("Oscar"));
    }

    @Test void partyWhereSeparatePrefixCleanedAsAway() {
        String[] r = PartyStateService.normalizePartyState("away", "separate (watching)");
        assertEquals("away", r[0]);
        assertEquals("watching", r[1]);
    }

    @Test void applyNpcStatusIgnoresLeftForPartyMember() throws Exception {
        Actor ally = actor("c_ally", "Ally");
        ActorStore repo = mock(ActorStore.class);
        when(repo.findByKind(ActorKind.INDIVIDUAL)).thenReturn(List.of(ally));
        when(repo.findByName("Ally")).thenReturn(Optional.of(ally));
        NpcStatusService svc = new NpcStatusService(new DefaultActorReader(repo));
        SaveState st = save();
        st.getData().put("party", new ArrayList<>(List.of("c_ally")));
        svc.applyNpcStatus(st, om.readTree("{\"Ally\":\"left\"}"), null);
        Map<?, ?> status = (Map<?, ?>) st.getData().get("npcStatus");
        assertFalse(status.containsKey("Ally"));
    }

    @Test void sanitizeNpcStatusDropsLeftForPartyMember() {
        Actor ally = actor("c_ally", "Ally");
        ActorStore repo = mock(ActorStore.class);
        when(repo.findByName("Ally")).thenReturn(Optional.of(ally));
        NpcStatusService svc = new NpcStatusService(new DefaultActorReader(repo));
        SaveState st = save();
        st.getData().put("party", new ArrayList<>(List.of("c_ally")));
        st.getData().put("npcStatus", new LinkedHashMap<>(Map.of("Ally", "left")));
        svc.sanitizeNpcStatus(st);
        assertTrue(((Map<?, ?>) st.getData().get("npcStatus")).isEmpty());
    }

    @Test void autoDetectDoesNotCaptureWhenHoldingObject() {
        Actor oscar = actor("c_oscar", "Oscar");
        NpcStatusService svc = npcService(List.of(oscar));
        SaveState st = save();
        svc.autoDetectCaptures(st, "Oscar指尖按住，眼睛扫着站台。");
        Map<?, ?> status = (Map<?, ?>) st.getData().get("npcStatus");
        assertFalse(status.containsKey("Oscar"));
    }

    @Test void sanitizeNpcStatusDropsUnknownWords() {
        NpcStatusService svc = npcService(List.of());
        SaveState st = save();
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("Crow", "制服");
        raw.put("Wolf", "离开");
        raw.put("Other", "发呆");
        st.getData().put("npcStatus", raw);
        svc.sanitizeNpcStatus(st);
        Map<?, ?> status = (Map<?, ?>) st.getData().get("npcStatus");
        assertEquals("captured", status.get("Crow"));
        assertEquals("left", status.get("Wolf"));
        assertFalse(status.containsKey("Other"));
    }

    @Test void autoDetectSkipsPartyAndRemoteActors() {
        Actor ally = actor("c_ally", "Ally");
        Actor remote = actor("c_remote", "Remote");
        remote.getData().put("remote", true);
        NpcStatusService svc = npcService(List.of(ally, remote));
        SaveState st = save();
        st.getData().put("party", new ArrayList<>(List.of("c_ally", "c_remote")));
        svc.autoDetectCaptures(st, "Hero 制服 Ally。Hero 按住 Remote。");
        Map<?, ?> status = (Map<?, ?>) st.getData().get("npcStatus");
        assertFalse(status.containsKey("Ally"));
        assertFalse(status.containsKey("Remote"));
    }

    @Test void applyNpcStatusIgnoresPhysicalStatusForRemoteActor() throws Exception {
        Actor remote = actor("c_remote", "Remote");
        remote.getData().put("remote", true);
        ActorStore repo = mock(ActorStore.class);
        when(repo.findByKind(ActorKind.INDIVIDUAL)).thenReturn(List.of(remote));
        when(repo.findByName("Remote")).thenReturn(Optional.of(remote));
        NpcStatusService svc = new NpcStatusService(new DefaultActorReader(repo));
        SaveState st = save();
        svc.applyNpcStatus(st, om.readTree("{\"Remote\":\"captured\"}"), null);
        Map<?, ?> status = (Map<?, ?>) st.getData().get("npcStatus");
        assertFalse(status.containsKey("Remote"));
    }

    @Test void observerTextSanitizerReplacesHiddenTrueNameEvenWithoutSecrets() {
        Actor other = actor("c_other", "灰狼");
        other.getData().put("publicName", "拎旧皮箱的洋人");
        other.getData().put("publicInfo", Map.of("publicName", "拎旧皮箱的洋人"));
        Actor observer = actor("c_obs", "Observer");
        KnowledgeService ks = mock(KnowledgeService.class);
        when(ks.authorizedSecretIds("c_obs", null)).thenReturn(java.util.Set.of());
        when(ks.allSecretDescriptors()).thenReturn(List.of());
        when(ks.secretInfoView(org.mockito.ArgumentMatchers.any())).thenReturn(Map.of("trueName", "灰狼"));
        when(ks.publicInfoView(org.mockito.ArgumentMatchers.any())).thenReturn(Map.of("publicName", "拎旧皮箱的洋人"));
        when(ks.secretsOf(other)).thenReturn(List.of());
        ActorStore repo = mock(ActorStore.class);
        when(repo.findByKind(ActorKind.INDIVIDUAL)).thenReturn(List.of(other, observer));
        when(repo.findByKind(ActorKind.REGION)).thenReturn(List.of());
        ObserverTextSanitizer svc = new ObserverTextSanitizer(ks, new com.wanxiang.engine.service.read.DefaultActorReader(repo),
                mock(ArcStore.class), mock(ScenarioContentStore.class));
        String out = svc.sanitizeForObserver(null, observer, "灰狼拎着旧皮箱");
        assertFalse(out.contains("灰狼"), "即使角色没有配置 secrets，未识破真名也必须替换为公开称呼");
        assertTrue(out.contains("拎旧皮箱的洋人"));
    }

    @Test void actorReaderResolvesPublicNameAndAliases() {
        Actor wolf = actor("c_wolf", "Wolf");
        wolf.getData().put("publicName", "SuitcaseMan");
        ActorStore repo = mock(ActorStore.class);
        when(repo.findAll()).thenReturn(List.of(wolf));
        when(repo.findByName(anyString())).thenReturn(Optional.empty());
        DefaultActorReader reader = new DefaultActorReader(repo);
        assertEquals("c_wolf", reader.find("SuitcaseMan").orElseThrow().id());
    }

    @Test void actorReaderResolvesUniqueShortNameButNotAmbiguous() {
        Actor full = actor("c_maier", "赫伯特·迈尔");
        Actor other = actor("c_other", "奥斯卡");
        Actor ambiguousA = actor("c_a", "汉斯·迈尔");
        ActorStore repo = mock(ActorStore.class);
        when(repo.findAll()).thenReturn(List.of(full, other));
        when(repo.findByName(anyString())).thenReturn(Optional.empty());
        DefaultActorReader reader = new DefaultActorReader(repo);
        assertEquals("c_maier", reader.find("迈尔").orElseThrow().id(), "unique suffix short name should resolve to full actor");

        when(repo.findAll()).thenReturn(List.of(full, ambiguousA));
        assertTrue(new DefaultActorReader(repo).find("迈尔").isEmpty(), "ambiguous short name must not guess");
    }

    @Test void npcStatusMergesAliasDuplicatesAndAutoDetectsPublicName() {
        Actor wolf = actor("c_wolf", "Wolf");
        wolf.getData().put("publicName", "SuitcaseMan");
        ActorStore repo = mock(ActorStore.class);
        when(repo.findByKind(ActorKind.INDIVIDUAL)).thenReturn(List.of(wolf));
        when(repo.findAll()).thenReturn(List.of(wolf));
        NpcStatusService svc = new NpcStatusService(new DefaultActorReader(repo));
        SaveState st = save();
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("Wolf", "captured");
        raw.put("SuitcaseMan", "captured");
        raw.put("Ghost", "left");
        st.getData().put("npcStatus", raw);
        svc.sanitizeNpcStatus(st);
        Map<?, ?> status = (Map<?, ?>) st.getData().get("npcStatus");
        assertEquals("captured", status.get("Wolf"));
        assertFalse(status.containsKey("SuitcaseMan"), "同一角色的公开称呼重复条目应合并");
        assertEquals(2, status.size());

        SaveState st2 = save();
        svc.autoDetectCaptures(st2, "SuitcaseMan 被制服，按在墙边。");
        Map<?, ?> status2 = (Map<?, ?>) st2.getData().get("npcStatus");
        assertEquals("captured", status2.get("Wolf"), "叙事里的公开称呼应能识别为同一角色");
    }

    @Test void ephemeralFactsAreDetected() {
        assertTrue(FactTextPolicy.isEphemeralFact("阿栎正在核对登记簿"));
        assertTrue(FactTextPolicy.isEphemeralFact("车牌归属尚未查明"));
        assertTrue(FactTextPolicy.isEphemeralFact("回执未到，仍待核对"));
        assertFalse(FactTextPolicy.isEphemeralFact("站前停着一辆黑色包车"));
        assertFalse(FactTextPolicy.isEphemeralFact("客栈后堂很小，只有两张桌子"));
    }

    @Test void ruleLikeFactsAreDetected() {
        assertTrue(FactTextPolicy.isRuleLikeFact("慕尼黑货运场调度小屋：调度员认场部签章，但须问询者指明签章条子上的签字人姓名，否则不翻登记簿。"));
        assertTrue(FactTextPolicy.isRuleLikeFact("慕尼黑货运场：记者问运务须先到场部登记处递条子、签字盖章，才能进入作业股道。"));
        assertFalse(FactTextPolicy.isRuleLikeFact("站前停着一辆黑色包车"));
        assertFalse(FactTextPolicy.isRuleLikeFact("客栈后堂很小，只有两张桌子"));
    }

    // ================= fact validation =================

    private FactValidator factValidator() {
        Actor hero = actor(PLAYER, "Hero");
        Actor ally = actor("c_ally", "Ally", "AllyAlias");
        return new FactValidator(actorReader(hero, ally));
    }

    @Test void factValidatorRejectsEmpty() throws Exception {
        assertNotNull(factValidator().validateAndNormalizeFacts(om.readTree("[]"), om.readTree("{}"), PLAYER));
    }

    @Test void factValidatorRejectsVagueActor() throws Exception {
        String p = factValidator().validateAndNormalizeFacts(
                om.readTree("[{\"actor\":\"anonymous\",\"did\":\"walked\"}]"), om.readTree("{}"), PLAYER);
        assertNotNull(p);
        assertTrue(p.contains("anonymous"));
    }

    @Test void factValidatorRejectsUnknownActor() throws Exception {
        String p = factValidator().validateAndNormalizeFacts(
                om.readTree("[{\"actor\":\"Stranger\"}]"), om.readTree("{}"), PLAYER);
        assertNotNull(p);
        assertTrue(p.contains("Stranger"));
    }

    @Test void factValidatorAcceptsPendingNewActor() throws Exception {
        JsonNode facts = om.readTree("[{\"actor\":\"" + PLAYER + "\"},{\"actor\":\"NewGuy\"}]");
        JsonNode deltas = om.readTree("{\"new_actors\":[{\"name\":\"NewGuy\",\"role\":\"porter\"}]}");
        assertNull(factValidator().validateAndNormalizeFacts(facts, deltas, PLAYER));
    }

    @Test void factValidatorRequiresPlayerFact() throws Exception {
        String p = factValidator().validateAndNormalizeFacts(
                om.readTree("[{\"actor\":\"Ally\"}]"), om.readTree("{}"), PLAYER);
        assertNotNull(p);
        assertTrue(p.contains("Hero"));
    }

    @Test void factValidatorNormalizesNameAndAliasToId() throws Exception {
        JsonNode facts = om.readTree("[{\"actor\":\"Hero\"},{\"actor\":\"AllyAlias\"}]");
        assertNull(factValidator().validateAndNormalizeFacts(facts, om.readTree("{}"), PLAYER));
        assertEquals(PLAYER, facts.get(0).path("actor").asText());
        assertEquals("Hero", facts.get(0).path("name").asText());
        assertEquals("c_ally", facts.get(1).path("actor").asText());
        assertEquals("Ally", facts.get(1).path("name").asText());
    }

    @Test void factValidatorNormalizesPerceivedByAndAlignsWithPlayerVisibility() throws Exception {
        JsonNode facts = om.readTree("["
                + "{\"actor\":\"Hero\",\"did\":\"公开行动\",\"visible\":\"full\",\"perceived_by\":[\"Hero\",\"AllyAlias\"]},"
                + "{\"actor\":\"Ally\",\"did\":\"暗处行动\",\"visible\":\"hidden\",\"perceived_by\":[\"Ally\",\"Hero\"]},"
                + "{\"actor\":\"Ally\",\"did\":\"被瞥见\",\"visible\":\"partial\",\"perceived_by\":[\"Ally\"],\"player_sees\":\"a shadow\"}"
                + "]");
        assertNull(factValidator().validateAndNormalizeFacts(facts, om.readTree("{}"), PLAYER));

        // full：玩家 + actor + 显式感知者（别名规范成 id）
        assertEquals("full", facts.get(0).path("visible").asText());
        List<String> p0 = new java.util.ArrayList<>();
        facts.get(0).path("perceived_by").forEach(n -> p0.add(n.asText()));
        assertTrue(p0.contains(PLAYER));
        assertTrue(p0.contains("c_ally"));

        // hidden：玩家被强制移出，只保留真正知情的 NPC actor
        assertEquals("hidden", facts.get(1).path("visible").asText());
        List<String> p1 = new java.util.ArrayList<>();
        facts.get(1).path("perceived_by").forEach(n -> p1.add(n.asText()));
        assertEquals(List.of("c_ally"), p1);

        // partial：玩家 + actor 都在 perceived_by
        assertEquals("partial", facts.get(2).path("visible").asText());
        List<String> p2 = new java.util.ArrayList<>();
        facts.get(2).path("perceived_by").forEach(n -> p2.add(n.asText()));
        assertTrue(p2.contains(PLAYER));
        assertTrue(p2.contains("c_ally"));
    }

    @Test void factValidatorDefaultsPerceivedByForLegacyFacts() throws Exception {
        JsonNode facts = om.readTree("["
                + "{\"actor\":\"Hero\",\"did\":\"legacy full\"},"
                + "{\"actor\":\"Ally\",\"did\":\"legacy hidden\",\"visible\":\"hidden\"},"
                + "{\"actor\":\"Ally\",\"did\":\"legacy full ally\",\"visible\":\"full\"}"
                + "]");
        assertNull(factValidator().validateAndNormalizeFacts(facts, om.readTree("{}"), PLAYER));
        assertEquals("full", facts.get(0).path("visible").asText());
        assertEquals(PLAYER, facts.get(0).path("perceived_by").get(0).asText());
        assertEquals("hidden", facts.get(1).path("visible").asText());
        List<String> p1 = new java.util.ArrayList<>();
        facts.get(1).path("perceived_by").forEach(n -> p1.add(n.asText()));
        assertEquals(List.of("c_ally"), p1);
        List<String> p2 = new java.util.ArrayList<>();
        facts.get(2).path("perceived_by").forEach(n -> p2.add(n.asText()));
        assertTrue(p2.contains(PLAYER) && p2.contains("c_ally"));
    }

    // ================= transient actors =================

    private ActorStore mockActorStore(List<Actor> store) {
        ActorStore repo = mock(ActorStore.class);
        when(repo.findByName(anyString())).thenAnswer(inv ->
                store.stream().filter(a -> a.getName().equals(inv.getArgument(0))).findFirst());
        when(repo.findAll()).thenAnswer(inv -> new ArrayList<>(store));
        when(repo.save(any(Actor.class))).thenAnswer(inv -> {
            Actor a = inv.getArgument(0);
            store.removeIf(x -> x.getId().equals(a.getId()));
            store.add(a);
            return a;
        });
        doAnswer(inv -> {
            Actor a = inv.getArgument(0);
            store.removeIf(x -> x.getId().equals(a.getId()));
            return null;
        }).when(repo).delete(any(Actor.class));
        when(repo.existsById(anyString())).thenAnswer(inv ->
                store.stream().anyMatch(a -> a.getId().equals(inv.getArgument(0))));
        when(repo.findById(anyString())).thenAnswer(inv ->
                store.stream().filter(a -> a.getId().equals(inv.getArgument(0))).findFirst());
        return repo;
    }

    private TransientActorService transientService(ActorStore repo) {
        ScenarioContentStore contentStore = mock(ScenarioContentStore.class);
        Template tpl = Template.builder().id("tpl_temp").name("Temp")
                .data(new HashMap<>(Map.of("transientBase", true))).build();
        when(contentStore.findAllTemplates()).thenReturn(List.of(tpl));
        IdGen idGen = mock(IdGen.class);
        AtomicInteger seq = new AtomicInteger();
        when(idGen.next(anyString())).thenAnswer(inv -> inv.getArgument(0) + "_" + seq.incrementAndGet());
        return new TransientActorService(repo, contentStore, idGen, new DefaultActorReader(repo));
    }

    @Test void transientActorUsesMarkedTemplateAndExpiresAfterThreeTurns() throws Exception {
        List<Actor> store = new ArrayList<>();
        ActorStore repo = mockActorStore(store);
        TransientActorService svc = transientService(repo);
        SaveState st = save();
        svc.registerNewActors(om.readTree("[{\"name\":\"TempA\",\"role\":\"porter\"}]"), st);
        Actor a = store.get(0);
        assertTrue(svc.isTransient(a));
        assertEquals("tpl_temp", a.getTemplates().get(0));
        assertEquals(1, ((Number) a.getData().get("createdTurn")).intValue());

        st.getData().put("turnNo", 3);
        svc.expireTransientActors(st);
        assertTrue(store.isEmpty());
    }

    private Template transientTemplate(String id, String name, boolean base, boolean isDefault, List<String> tags) {
        Map<String, Object> data = new HashMap<>();
        data.put("transientBase", base);
        data.put("default", isDefault);
        data.put("tags", tags);
        data.put("speech", "speech-" + id);
        return Template.builder().id(id).name(name).data(data).build();
    }

    private TransientActorService transientServiceWithTemplates(ActorStore repo, List<Template> templates) {
        ScenarioContentStore contentStore = mock(ScenarioContentStore.class);
        when(contentStore.findAllTemplates()).thenReturn(templates);
        IdGen idGen = mock(IdGen.class);
        AtomicInteger seq = new AtomicInteger();
        when(idGen.next(anyString())).thenAnswer(inv -> inv.getArgument(0) + "_" + seq.incrementAndGet());
        return new TransientActorService(repo, contentStore, idGen, new DefaultActorReader(repo));
    }

    @Test void transientActorSelectsAmongMultipleTemplatesByExplicitTagAndDefault() throws Exception {
        List<Actor> store = new ArrayList<>();
        ActorStore repo = mockActorStore(store);
        List<Template> templates = List.of(
                transientTemplate("t_generic", "Generic", true, false, List.of("通用")),
                transientTemplate("t_de", "German", true, true, List.of("德国", "德语")),
                transientTemplate("t_us", "American", true, false, List.of("美国", "美国人", "英语")),
                transientTemplate("t_gb", "British", true, false, List.of("英国", "英国人", "英语")),
                transientTemplate("t_fixed", "FixedOnly", false, false, List.of("美国")));
        TransientActorService svc = transientServiceWithTemplates(repo, templates);
        SaveState st = save();
        svc.registerNewActors(om.readTree("["
                + "{\"name\":\"John\",\"role\":\"美国商人\",\"template\":\"t_gb\"},"
                + "{\"name\":\"Arthur\",\"role\":\"英国记者\"},"
                + "{\"name\":\"Hans\",\"role\":\"本地车夫\"},"
                + "{\"name\":\"Bob\",\"role\":\"美国游客\",\"template\":\"missing_tpl\"},"
                + "{\"name\":\"Cara\",\"role\":\"游客\",\"template\":\"t_fixed\"}"
                + "]"), st);

        assertEquals("t_gb", store.stream().filter(a -> a.getName().equals("John")).findFirst().orElseThrow().getTemplates().get(0),
                "显式指定且合法的路人模板优先于标签匹配");
        assertEquals("t_gb", store.stream().filter(a -> a.getName().equals("Arthur")).findFirst().orElseThrow().getTemplates().get(0),
                "未指定 template 时按 role 标签匹配");
        assertEquals("t_de", store.stream().filter(a -> a.getName().equals("Hans")).findFirst().orElseThrow().getTemplates().get(0),
                "没有标签命中时使用 default=true 的默认模板");
        assertEquals("t_us", store.stream().filter(a -> a.getName().equals("Bob")).findFirst().orElseThrow().getTemplates().get(0),
                "显式模板无效时按 role 标签匹配");
        assertEquals("t_de", store.stream().filter(a -> a.getName().equals("Cara")).findFirst().orElseThrow().getTemplates().get(0),
                "非 transientBase 模板不能被选为路人模板，退回默认模板");

        List<Map<String, Object>> catalog = svc.transientTemplateCatalog();
        assertEquals(List.of("t_de", "t_gb", "t_generic", "t_us"), catalog.stream().map(x -> x.get("id")).toList());
        assertEquals(List.of("美国", "美国人", "英语"), catalog.stream().filter(x -> "t_us".equals(x.get("id"))).findFirst().orElseThrow().get("tags"));
        assertEquals(true, catalog.stream().filter(x -> "t_de".equals(x.get("id"))).findFirst().orElseThrow().get("default"));
    }

    @Test void transientFollowerWithModeIsProtectedThenRemoved() throws Exception {
        List<Actor> store = new ArrayList<>();
        ActorStore repo = mockActorStore(store);
        TransientActorService svc = transientService(repo);
        SaveState st = save();
        svc.registerNewActors(om.readTree("[{\"name\":\"TempB\",\"role\":\"guide\"}]"), st);

        SaveStateData stateData = SaveStateData.of(st);
        Map<String, Object> pst = new LinkedHashMap<>(stateData.partyStatus());
        pst.put("TempB", new LinkedHashMap<>(Map.of("mode", "with", "where", "guiding")));
        stateData.partyStatus(pst);
        st.getData().put("turnNo", 4);
        svc.expireTransientActors(st);
        assertFalse(store.isEmpty());

        pst.remove("TempB");
        stateData.partyStatus(pst);
        svc.expireTransientActors(st);
        assertTrue(store.isEmpty());
    }

    @Test void touchTransientActorRefreshesLastSeenTurn() throws Exception {
        List<Actor> store = new ArrayList<>();
        ActorStore repo = mockActorStore(store);
        TransientActorService svc = transientService(repo);
        SaveState st = save();
        svc.registerNewActors(om.readTree("[{\"name\":\"TempC\",\"role\":\"driver\"}]"), st);
        st.getData().put("turnNo", 2);
        svc.touchTransientActors(st, "You thank TempC.");
        Actor a = store.get(0);
        assertEquals(3, ((Number) a.getData().get("lastSeenTurn")).intValue());
    }

    @Test void registerNewActorsIgnoresPlayerCoverIdentity() throws Exception {
        List<Actor> store = new ArrayList<>();
        Actor player = actor(PLAYER, "Hero");
        player.getData().put("cover", Map.of("name", "Viktor Maier (Reporter)"));
        store.add(player);
        ActorStore repo = mockActorStore(store);
        ScenarioContentStore contentStore = mock(ScenarioContentStore.class);
        when(contentStore.findAllTemplates()).thenReturn(List.of());
        IdGen idGen = mock(IdGen.class);
        when(idGen.next(anyString())).thenReturn("c_temp1");
        TransientActorService svc = new TransientActorService(repo, contentStore, idGen, new DefaultActorReader(repo));
        SaveState st = save();
        svc.registerNewActors(om.readTree("[{\"name\":\"Viktor Maier\",\"role\":\"reporter\"},{\"name\":\"Temp\",\"role\":\"guide\"}]"), st);
        assertTrue(actorRepoHasName(store, "Viktor Maier") == false);
        assertTrue(actorRepoHasName(store, "Temp"));
    }

    @Test void registerNewActorsMergesShortNameAliasInsteadOfCreatingDuplicate() throws Exception {
        List<Actor> store = new ArrayList<>();
        Actor existing = actor("c_maier", "赫伯特·迈尔");
        existing.getData().put("transient", true);
        store.add(existing);
        ActorStore repo = mockActorStore(store);
        ScenarioContentStore contentStore = mock(ScenarioContentStore.class);
        when(contentStore.findAllTemplates()).thenReturn(List.of());
        IdGen idGen = mock(IdGen.class);
        when(idGen.next(anyString())).thenReturn("c_should_not_exist");
        TransientActorService svc = new TransientActorService(repo, contentStore, idGen, new DefaultActorReader(repo));
        svc.registerNewActors(om.readTree("[{\"name\":\"迈尔\",\"role\":\"调度员\"}]"), save());
        assertEquals(1, store.size(), "简称不应重复建卡");
        assertTrue(((List<?>) store.get(0).getData().get("aliases")).contains("迈尔"));
    }

    private boolean actorRepoHasName(List<Actor> store, String name) {
        return store.stream().anyMatch(a -> a.getName().equals(name));
    }

    // ================= world intents / threats =================

    private Arc testArc() {
        Map<String, Object> data = new HashMap<>();
        data.put("threats", List.of(
                Map.of("name", "ThreatA", "hoursPerStep", 2, "steps", List.of("a1", "a2", "a3", "a4"), "failOutcome", "fail_a"),
                Map.of("name", "ThreatB", "hoursPerStep", 2, "steps", List.of("b1", "b2", "b3"), "failOutcome", "fail_b")));
        return Arc.builder().id(ARC).title("Test").cause("cause").truth("truth")
                .status("ACTIVE").data(data).build();
    }

    private WorldIntentService worldIntent(Arc arc, List<Event> saved, Map<String, Actor> actors) {
        ArcStore arcStore = mock(ArcStore.class);
        when(arcStore.findArcById(arc.getId())).thenReturn(Optional.of(arc));
        when(arcStore.saveArc(any(Arc.class))).thenAnswer(inv -> inv.getArgument(0));
        EventStore eventRepo = mock(EventStore.class);
        when(eventRepo.save(any(Event.class))).thenAnswer(inv -> {
            Event e = inv.getArgument(0);
            saved.add(e);
            return e;
        });
        IdGen idGen = mock(IdGen.class);
        AtomicInteger seq = new AtomicInteger();
        when(idGen.next(anyString())).thenAnswer(inv -> inv.getArgument(0) + "_" + seq.incrementAndGet());
        ActorStore actorRepo = mock(ActorStore.class);
        when(actorRepo.findById(anyString())).thenAnswer(inv -> Optional.ofNullable(actors.get((String) inv.getArgument(0))));
        when(actorRepo.findByName(anyString())).thenAnswer(inv -> Optional.ofNullable(actors.get((String) inv.getArgument(0))));
        when(actorRepo.findAll()).thenReturn(new ArrayList<>(actors.values()));
        return new WorldIntentService(arcStore, eventRepo, idGen, new DefaultActorReader(actorRepo));
    }

    private WorldIntentService threatEngine(Arc arc, List<Event> saved) {
        return worldIntent(arc, saved, Map.of());
    }

    @Test void threatAdvancesOneStepPerTwoHours() {
        Arc arc = testArc();
        WorldIntentService engine = threatEngine(arc, new ArrayList<>());
        SaveState st = save();
        engine.advanceThreats(st, 120);
        Map<?, ?> prog = (Map<?, ?>) st.getData().get("threatProgress");
        assertEquals(1, ((Number) ((Map<?, ?>) prog.get("ThreatA")).get("step")).intValue());
        assertEquals(0, ((Number) ((Map<?, ?>) prog.get("ThreatA")).get("minutes")).intValue());
        assertEquals(1, ((Number) ((Map<?, ?>) prog.get("ThreatB")).get("step")).intValue());
        assertNull(st.getData().get("ending"));
    }

    @Test void threatMinutesAccumulateAcrossTurns() {
        WorldIntentService engine = threatEngine(testArc(), new ArrayList<>());
        SaveState st = save();
        engine.advanceThreats(st, 60);
        Map<?, ?> prog = (Map<?, ?>) st.getData().get("threatProgress");
        assertEquals(0, ((Number) ((Map<?, ?>) prog.get("ThreatA")).get("step")).intValue());
        assertEquals(60, ((Number) ((Map<?, ?>) prog.get("ThreatA")).get("minutes")).intValue());
        engine.advanceThreats(st, 60);
        prog = (Map<?, ?>) st.getData().get("threatProgress");
        assertEquals(1, ((Number) ((Map<?, ?>) prog.get("ThreatA")).get("step")).intValue());
        assertEquals(0, ((Number) ((Map<?, ?>) prog.get("ThreatA")).get("minutes")).intValue());
    }

    @Test void capturedThreatFreezesButLeftStillAdvances() {
        WorldIntentService engine = threatEngine(testArc(), new ArrayList<>());
        SaveState st = save();
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("ThreatA", "captured");
        status.put("ThreatB", "left");
        st.getData().put("npcStatus", status);
        engine.advanceThreats(st, 120);
        Map<?, ?> prog = (Map<?, ?>) st.getData().get("threatProgress");
        assertNull(prog.get("ThreatA"));
        assertEquals(1, ((Number) ((Map<?, ?>) prog.get("ThreatB")).get("step")).intValue());
    }

    @Test void completedThreatATriggersFailEndingAndDoneArc() {
        Arc arc = testArc();
        List<Event> saved = new ArrayList<>();
        WorldIntentService engine = threatEngine(arc, saved);
        SaveState st = save();
        Map<String, Object> ps = new LinkedHashMap<>();
        ps.put("step", 3);
        ps.put("minutes", 0);
        Map<String, Object> prog = new LinkedHashMap<>();
        prog.put("ThreatA", ps);
        st.getData().put("threatProgress", prog);
        engine.advanceThreats(st, 120);
        assertEquals("fail_a", st.getData().get("ending"));
        assertEquals("DONE", arc.getStatus());
        assertTrue(saved.stream().anyMatch(e -> e.getSummary().contains("ThreatA") && e.getImportance() >= 1.0));
    }

    @Test void completedThreatBTriggersFailEnding() {
        WorldIntentService engine = threatEngine(testArc(), new ArrayList<>());
        SaveState st = save();
        Map<String, Object> ps = new LinkedHashMap<>();
        ps.put("step", 2);
        ps.put("minutes", 0);
        Map<String, Object> prog = new LinkedHashMap<>();
        prog.put("ThreatB", ps);
        st.getData().put("threatProgress", prog);
        engine.advanceThreats(st, 120);
        assertEquals("fail_b", st.getData().get("ending"));
    }

    @Test void multipleThreatsCompletingSameTurnKeepFirstEnding() {
        Arc arc = testArc();
        List<Event> saved = new ArrayList<>();
        WorldIntentService engine = threatEngine(arc, saved);
        SaveState st = save();
        Map<String, Object> prog = new LinkedHashMap<>();
        prog.put("ThreatA", new LinkedHashMap<>(Map.of("step", 3, "minutes", 0)));
        prog.put("ThreatB", new LinkedHashMap<>(Map.of("step", 2, "minutes", 0)));
        st.getData().put("threatProgress", prog);
        engine.advanceThreats(st, 120);
        assertEquals("fail_a", st.getData().get("ending"));
        assertEquals(1, saved.stream().filter(e -> e.getImportance() >= 1.0).count());
        Map<?, ?> after = (Map<?, ?>) st.getData().get("threatProgress");
        assertEquals(2, ((Number) ((Map<?, ?>) after.get("ThreatB")).get("step")).intValue());
    }

    @Test void existingEndingBlocksThreatAdvance() {
        WorldIntentService engine = threatEngine(testArc(), new ArrayList<>());
        SaveState st = save();
        st.getData().put("ending", "end_existing");
        engine.advanceThreats(st, 120);
        assertTrue(((Map<?, ?>) st.getData().get("threatProgress")).isEmpty());
        assertEquals("end_existing", st.getData().get("ending"));
    }

    @Test void intentProgressesAndCompletesWithNoticesAndEvents() throws Exception {
        List<Event> saved = new ArrayList<>();
        Actor ally = actor("c_ally", "Ally");
        WorldIntentService svc = worldIntent(testArc(), saved, Map.of("Ally", ally));
        SaveState st = save();
        svc.startIntents(st, om.readTree(
                "[{\"owner\":\"Ally\",\"goal\":\"Watch gate\",\"steps\":[\"go\",\"observe\",\"report\"],\"minutesPerStep\":30}]"));
        assertEquals(1, ((Map<?, ?>) st.getData().get("intents")).size());

        svc.advanceIntents(st, 30);
        Map<?, ?> im = (Map<?, ?>) ((Map<?, ?>) st.getData().get("intents")).values().iterator().next();
        assertEquals(1, ((Number) im.get("step")).intValue());
        assertEquals("active", im.get("status"));
        assertFalse(((List<?>) st.getData().get("intentNotices")).isEmpty());

        svc.advanceIntents(st, 60);
        im = (Map<?, ?>) ((Map<?, ?>) st.getData().get("intents")).values().iterator().next();
        assertEquals(3, ((Number) im.get("step")).intValue());
        assertEquals("done", im.get("status"));
        assertEquals(3, saved.size());
        List<?> notices = (List<?>) st.getData().get("intentNotices");
        assertTrue(notices.stream().anyMatch(x -> String.valueOf(x).contains("Ally")
                && String.valueOf(x).contains("Watch gate")));
    }

    @Test void intentRejectsUnknownOwnerDuplicateAndFreezesCapturedOwner() throws Exception {
        List<Event> saved = new ArrayList<>();
        Actor ally = actor("c_ally", "Ally");
        WorldIntentService svc = worldIntent(testArc(), saved, Map.of("Ally", ally));
        SaveState st = save();
        svc.startIntents(st, om.readTree("["
                + "{\"owner\":\"Ghost\",\"goal\":\"x\",\"steps\":[\"s1\"]},"
                + "{\"owner\":\"Ally\",\"goal\":\"Task\",\"steps\":[\"s1\",\"s2\"],\"minutesPerStep\":30},"
                + "{\"owner\":\"Ally\",\"goal\":\"Task\",\"steps\":[\"s1\"]}]"));
        Map<?, ?> intents = (Map<?, ?>) st.getData().get("intents");
        assertEquals(1, intents.size());

        Map<String, Object> status = new LinkedHashMap<>();
        status.put("Ally", "captured");
        st.getData().put("npcStatus", status);
        svc.advanceIntents(st, 120);
        Map<?, ?> im = (Map<?, ?>) ((Map<?, ?>) st.getData().get("intents")).values().iterator().next();
        assertEquals(0, ((Number) im.get("step")).intValue());
        assertEquals("active", im.get("status"));
        assertTrue(saved.isEmpty());
    }

    @Test void intentUpdatesCanMarkErrandDone() throws Exception {
        Actor ally = actor("c_ally", "Ally");
        WorldIntentService svc = worldIntent(testArc(), new ArrayList<>(), Map.of("Ally", ally));
        SaveState st = save();
        svc.startIntents(st, om.readTree("[{\"owner\":\"Ally\",\"goal\":\"Check ledger\",\"steps\":[\"a\",\"b\"]}]"));
        assertEquals(1, svc.applyIntentUpdates(st,
                om.readTree("[{\"owner\":\"Ally\",\"goal\":\"Check ledger\",\"status\":\"done\"}]")));
        Map<?, ?> im = (Map<?, ?>) ((Map<?, ?>) st.getData().get("intents")).values().iterator().next();
        assertEquals("done", im.get("status"));
        assertEquals(2, ((Number) im.get("step")).intValue());
        assertEquals(0, svc.applyIntentUpdates(st,
                om.readTree("[{\"owner\":\"Ally\",\"goal\":\"Check ledger\",\"status\":\"done\"}]")));
    }
}
