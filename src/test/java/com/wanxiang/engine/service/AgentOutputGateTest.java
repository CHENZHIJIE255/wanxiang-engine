package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.character.AgentOutputGate;
import com.wanxiang.engine.service.character.CharacterAgentService;
import com.wanxiang.engine.service.character.CharacterGoalService;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.knowledge.KnowledgeValidator;
import com.wanxiang.engine.service.read.DefaultActorReader;
import com.wanxiang.engine.service.secret.SecretClaimService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AgentOutputGateTest {

    private final ObjectMapper om = new ObjectMapper();

    @Test
    @SuppressWarnings("unchecked")
    void learnedSecretFromUnverifiedClaimIsRejectedAndNotTreatedAsKnown() throws Exception {
        Actor hero = Actor.builder().id("c_hero").name("沈砚").kind(ActorKind.INDIVIDUAL).control(Control.PLAYER).data(new HashMap<>()).build();
        Actor friend = Actor.builder().id("c_friend").name("朋友").kind(ActorKind.INDIVIDUAL).control(Control.AI).data(new HashMap<>()).build();
        Actor dealer = Actor.builder().id("c_dealer").name("毒贩").kind(ActorKind.INDIVIDUAL).control(Control.AI).data(new HashMap<>()).build();

        KnowledgeService knowledge = mock(KnowledgeService.class);
        KnowledgeValidator validator = mock(KnowledgeValidator.class);
        ActorStore actorRepo = mock(ActorStore.class);
        CharacterGoalService goals = mock(CharacterGoalService.class);
        SecretClaimService claims = mock(SecretClaimService.class);
        PrivateMessageService privateMessages = mock(PrivateMessageService.class);

        Map<String, Object> secret = new LinkedHashMap<>();
        secret.put("id", "s1");
        secret.put("ownerId", dealer.getId());
        secret.put("text", "毒贩其实是警察卧底");
        secret.put("keywords", List.of("警察", "卧底"));
        when(knowledge.allSecretDescriptors()).thenReturn(List.of(secret));
        when(knowledge.findSecret("s1")).thenReturn(secret);
        when(knowledge.authorizedSecretIds(anyString(), any())).thenReturn(Set.of());
        when(knowledge.impressionFor(anyString(), anyString())).thenReturn(null);
        when(knowledge.displayNameForView(anyString(), any())).thenReturn("朋友");
        when(knowledge.secretInfoView(any())).thenReturn(Map.of());
        when(knowledge.publicInfoView(any())).thenReturn(Map.of());
        when(knowledge.secretsOfView(any())).thenReturn(List.of());
        when(actorRepo.findById(anyString())).thenAnswer(inv -> {
            String id = inv.getArgument(0);
            if (hero.getId().equals(id)) return Optional.of(hero);
            if (friend.getId().equals(id)) return Optional.of(friend);
            if (dealer.getId().equals(id)) return Optional.of(dealer);
            return Optional.empty();
        });
        when(actorRepo.findByName(anyString())).thenAnswer(inv -> {
            String name = inv.getArgument(0);
            if (friend.getName().equals(name)) return Optional.of(friend);
            if (dealer.getName().equals(name)) return Optional.of(dealer);
            return Optional.empty();
        });
        when(goals.sanitizeProposalsView(any(), any(), any())).thenReturn(List.of());
        when(goals.sanitizeGoalUpdatesView(any(), any(), any())).thenReturn(List.of());
        when(privateMessages.sanitizeMessagesView(any(), any(), any())).thenReturn(List.of());
        when(claims.hasUnverifiedClaim(any(), eq("s1"), eq(hero.getId()))).thenReturn(true);
        when(validator.checkAgentOutputView(any(), any(), anyString(), any())).thenReturn(List.of());
        when(validator.checkPromptLeakView(any(), any(), any())).thenReturn(List.of());
        when(validator.evidenceSupports(anyString(), anyString())).thenReturn(true);
        when(validator.checkSecretLearning(any(), eq(friend.getId()), eq("s1"), anyString()))
                .thenAnswer(inv -> {
                    String ev = inv.getArgument(3, String.class);
                    return ev != null && (ev.contains("警察") || ev.contains("卧底"))
                            ? List.of() : List.of("没有证据");
                });

        AgentOutputGate gate = new AgentOutputGate(knowledge, validator, new DefaultActorReader(actorRepo), goals, claims, privateMessages);
        Map<String, Object> relation = new LinkedHashMap<>();
        relation.put("subject", "毒贩");
        relation.put("topic", "learned_secret");
        relation.put("secretId", "s1");
        relation.put("how", "听沈砚说他是警察卧底");
        relation.put("confidence", "known");
        CharacterAgentService.AgentContribution parsed = new CharacterAgentService.AgentContribution(
                friend.getId(), friend.getName(), "我明白了", "点头", null, null, null,
                List.of(relation), false, List.of());

        SaveState st = SaveState.builder().slot("slot1").day(1).hour(8).minute(0)
                .playerId(hero.getId()).locationId("r_street").data(new LinkedHashMap<>(Map.of("turnNo", 0))).build();
        var result = gate.validate(st, List.of(parsed), om.readTree("[]"), "我指着他说：你是警察卧底！");

        assertEquals(1, result.size());
        assertTrue(result.get(0).relations().isEmpty(), "仅凭未证实指控不能生成 learned_secret 已知关系");
        ArgumentCaptor<String> evidenceCaptor = ArgumentCaptor.forClass(String.class);
        verify(validator).checkSecretLearning(any(), eq(friend.getId()), eq("s1"), evidenceCaptor.capture());
        assertFalse(evidenceCaptor.getValue().contains("警察"));
        assertFalse(evidenceCaptor.getValue().contains("卧底"));
    }
}
