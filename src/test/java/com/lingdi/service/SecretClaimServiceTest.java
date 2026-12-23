package com.lingdi.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lingdi.entity.Actor;
import com.lingdi.entity.ActorKind;
import com.lingdi.entity.Control;
import com.lingdi.entity.SaveState;
import com.lingdi.repo.ActorRepo;
import com.lingdi.service.knowledge.KnowledgeService;
import com.lingdi.service.secret.SecretClaimService;
import com.lingdi.service.secret.SecretStateStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SecretClaimServiceTest {

    private final ObjectMapper om = new ObjectMapper();
    private Actor hero;
    private Actor dealer;
    private Actor friend;
    private ActorRepo actorRepo;
    private ActorDirectory dir;
    private KnowledgeService knowledge;
    private SecretClaimService service;
    private SaveState st;
    private JsonNode facts;

    @BeforeEach
    void setUp() throws Exception {
        hero = Actor.builder().id("c_hero").name("沈砚").kind(ActorKind.INDIVIDUAL).control(Control.PLAYER).data(new HashMap<>()).build();
        dealer = Actor.builder().id("c_dealer").name("毒贩").kind(ActorKind.INDIVIDUAL).control(Control.AI).data(new HashMap<>()).build();
        friend = Actor.builder().id("c_friend").name("朋友").kind(ActorKind.INDIVIDUAL).control(Control.AI).data(new HashMap<>()).build();
        actorRepo = mock(ActorRepo.class);
        when(actorRepo.findById(anyString())).thenAnswer(inv -> {
            String id = inv.getArgument(0);
            if (hero.getId().equals(id)) return java.util.Optional.of(hero);
            if (dealer.getId().equals(id)) return java.util.Optional.of(dealer);
            if (friend.getId().equals(id)) return java.util.Optional.of(friend);
            return java.util.Optional.empty();
        });
        when(actorRepo.findAll()).thenReturn(List.of(hero, dealer, friend));
        dir = mock(ActorDirectory.class);
        when(dir.find(anyString())).thenAnswer(inv -> {
            String k = inv.getArgument(0);
            if (k == null) return null;
            if (k.equals(hero.getId()) || k.equals(hero.getName())) return hero;
            if (k.equals(dealer.getId()) || k.equals(dealer.getName())) return dealer;
            if (k.equals(friend.getId()) || k.equals(friend.getName())) return friend;
            return null;
        });
        when(dir.nameOf(anyString())).thenAnswer(inv -> {
            String id = inv.getArgument(0);
            if (hero.getId().equals(id)) return hero.getName();
            if (dealer.getId().equals(id)) return dealer.getName();
            if (friend.getId().equals(id)) return friend.getName();
            return id;
        });
        knowledge = mock(KnowledgeService.class);
        Map<String, Object> secret = new LinkedHashMap<>();
        secret.put("id", "s_dealer_cop");
        secret.put("ownerId", dealer.getId());
        secret.put("text", "毒贩其实是警察卧底");
        secret.put("keywords", List.of("警察", "卧底"));
        when(knowledge.allSecretDescriptors()).thenReturn(List.of(secret));
        when(knowledge.authorizedSecretIds(anyString(), any())).thenReturn(Set.of());
        Map<String, Object> trusted = new LinkedHashMap<>();
        trusted.put("attitude", "trusted");
        Map<String, Object> hostile = new LinkedHashMap<>();
        hostile.put("attitude", "hostile");
        when(knowledge.impressionFor(friend.getId(), hero.getId())).thenReturn(trusted);
        when(knowledge.impressionFor(dealer.getId(), hero.getId())).thenReturn(hostile);
        service = new SecretClaimService(om, actorRepo, dir, knowledge, new SecretStateStore());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("turnNo", 0);
        data.put("npcStatus", new LinkedHashMap<>());
        st = SaveState.builder().slot("slot1").day(1).hour(8).minute(0).playerId(hero.getId()).locationId("r_street").data(data).build();
        facts = om.readTree("""
                [{"actor":"c_hero","name":"沈砚","did":"当众说","result":"他是警察卧底","visible":"full",
                  "perceived_by":["c_hero","c_dealer","c_friend"]}]
                """);
    }

    @Test
    @SuppressWarnings("unchecked")
    void unauthorizedAccusationBecomesUnverifiedClaimWithoutGrantingKnowledge() {
        List<Map<String, Object>> claims = service.detectPlayerClaims(st, "我指着他说：你就是那个警察卧底！", facts, null);
        assertEquals(1, claims.size());
        Map<String, Object> c = claims.get(0);
        assertEquals("unverified", c.get("status"));
        assertEquals("s_dealer_cop", c.get("targetSecretId"));
        assertEquals(dealer.getId(), c.get("targetOwnerId"));
        assertEquals(hero.getId(), c.get("claimantId"));
        assertEquals("unverified", c.get("confidence"));
        assertEquals("unverified", c.get("authenticity"));
        assertTrue(c.get("evidence") instanceof Map<?, ?>);
        Map<?, ?> createdEv = (Map<?, ?>) c.get("evidence");
        assertEquals("testimony", createdEv.get("type"));
        assertEquals(false, createdEv.get("verified"));
        assertEquals(false, createdEv.get("verifiable"));
        assertTrue(((List<String>) c.get("heardBy")).containsAll(List.of(dealer.getId(), friend.getId())));
        assertFalse(((List<String>) c.get("heardBy")).contains(hero.getId()));

        // 未落库前 st.data 没有 claim；merge in memory 仅用于同回合视图/闸门
        assertNull(st.getData().get(SecretStateStore.KEY_CLAIMS));
        service.mergeClaimsInMemory(st, claims);
        assertTrue(service.hasUnverifiedClaim(st, "s_dealer_cop", hero.getId()));
        service.applyClaims(st, claims);
        List<Map<String, Object>> forDealer = service.claimsFor(st, dealer.getId());
        assertEquals(1, forDealer.size());
        assertEquals(true, forDealer.get(0).get("isTarget"));
        assertEquals("hostile", forDealer.get(0).get("claimantAttitude"));
        assertEquals("low", forDealer.get(0).get("trustLevel"));
        assertEquals("unverified", forDealer.get(0).get("confidence"));
        Map<?, ?> viewEv = (Map<?, ?>) forDealer.get(0).get("evidence");
        assertEquals("testimony", viewEv.get("type"));
        assertEquals(false, viewEv.get("verified"));
        List<Map<String, Object>> forFriend = service.claimsFor(st, friend.getId());
        assertEquals(1, forFriend.size());
        assertEquals("trusted", forFriend.get(0).get("claimantAttitude"));
        assertEquals("high", forFriend.get(0).get("trustLevel"));
        assertEquals(false, forFriend.get(0).get("isTarget"));
        assertTrue(service.claimsFor(st, "c_other").isEmpty());
        String ctx = service.contextBlock(st);
        assertTrue(ctx.contains("未经证实"), ctx);
        assertTrue(ctx.contains("毒贩"), ctx);
        assertTrue(ctx.contains("警察卧底"), ctx);
        // 不应产生 secretExposures / 知识日志
        assertNull(st.getData().get("secretExposures"));
        assertNull(st.getData().get("secretKnowledgeLog"));
    }

    @Test
    void trustLevelMappingIsDeterministic() {
        assertEquals("high", SecretClaimService.trustLevel("trusted"));
        assertEquals("high", SecretClaimService.trustLevel("cooperative"));
        assertEquals("low", SecretClaimService.trustLevel("hostile"));
        assertEquals("low", SecretClaimService.trustLevel("suspicious"));
        assertEquals("medium", SecretClaimService.trustLevel("neutral"));
        assertEquals("unknown", SecretClaimService.trustLevel(""));
        assertEquals("high", SecretClaimService.trustLevel("35"));
        assertEquals("low", SecretClaimService.trustLevel("-30"));
    }

    @Test
    void authorizedPlayerKnowledgeIsNotTreatedAsClaim() {
        when(knowledge.authorizedSecretIds(hero.getId(), st)).thenReturn(Set.of("s_dealer_cop"));
        List<Map<String, Object>> claims = service.detectPlayerClaims(st, "我告诉大家他是警察卧底", facts, null);
        assertTrue(claims.isEmpty(), "玩家确实知道秘密时走正式 exposition，不应记为 claim");
    }
}
