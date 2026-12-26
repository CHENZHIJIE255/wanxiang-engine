package com.wanxiang.engine.service.combat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.combat.CombatMemoryDraft;
import com.wanxiang.engine.domain.combat.CombatOutcome;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatVitals;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.LlmGateway;
import com.wanxiang.engine.service.knowledge.KnowledgeValidator;
import com.wanxiang.engine.service.scenario.ScenarioPromptService;
import com.wanxiang.engine.service.store.ActorStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CombatMemoryServiceTest {

    private CombatMemoryDigestBuilder digestBuilder;
    private ScenarioPromptService prompts;
    private LlmGateway llm;
    private KnowledgeValidator validator;
    private ActorStore actorStore;
    private CombatMemoryService service;
    private SaveState save;
    private CombatState combat;
    private CombatOutcome outcome;
    private Actor ally;
    private CombatMemoryDigest allyDigest;
    private CombatMemoryDigest enemyDigest;

    @BeforeEach
    void setUp() {
        digestBuilder = mock(CombatMemoryDigestBuilder.class);
        prompts = mock(ScenarioPromptService.class);
        llm = mock(LlmGateway.class);
        validator = mock(KnowledgeValidator.class);
        actorStore = mock(ActorStore.class);
        service = new CombatMemoryService(digestBuilder, prompts, llm, new ObjectMapper(), validator, actorStore);
        ReflectionTestUtils.setField(service, "enabled", true);
        save = SaveState.builder().slot("slot1").day(1).hour(8).minute(0).playerId("c_hero")
                .data(new LinkedHashMap<>()).build();
        combat = new CombatState("enc_1", 1, List.of("c_hero"), 0, List.of(), 0, 1L, List.of());
        outcome = new CombatOutcome("enc_1", "allies", List.of("allies"), List.of("enemies"),
                List.of("c_hero"), List.of("c_enemy"), 1, 1, 1L);
        ally = Actor.builder().id("c_ally").name("阿岚").kind(ActorKind.INDIVIDUAL).control(Control.AI)
                .data(new LinkedHashMap<>()).build();
        Actor enemy = Actor.builder().id("c_enemy").name("敌人").kind(ActorKind.INDIVIDUAL).control(Control.AI)
                .data(new LinkedHashMap<>()).build();
        Actor hero = Actor.builder().id("c_hero").name("沈砚").kind(ActorKind.INDIVIDUAL).control(Control.PLAYER)
                .data(new LinkedHashMap<>()).build();
        Actor stranger = Actor.builder().id("c_stranger").name("陌生人").kind(ActorKind.INDIVIDUAL).control(Control.AI)
                .data(new LinkedHashMap<>()).build();
        allyDigest = CombatMemoryDigest.builder()
                .actor("c_ally", "阿岚").result("win").encounter("enc_1", 1, 1)
                .finalVitals(new CombatVitals(6, 10)).opponents(List.of("敌人")).allies(List.of("沈砚"))
                .damage(0, 0).relationFacts(List.of("阿岚 曾治疗你 5 点生命"))
                .highlights(List.of("阿岚（当时 HP 1/10）治疗 沈砚（当时 HP 5/10）5 点生命"))
                .visibleActorIds(List.of("c_ally", "c_hero", "c_enemy")).build();
        enemyDigest = CombatMemoryDigest.builder()
                .actor("c_enemy", "敌人").result("loss").encounter("enc_1", 1, 1)
                .finalVitals(new CombatVitals(0, 8)).opponents(List.of("沈砚", "阿岚")).allies(List.of())
                .damage(0, 4).relationFacts(List.of("沈砚 曾以你为目标 1 次（命中 1 次，造成 4 点伤害）"))
                .highlights(List.of("沈砚（当时 HP 10/10）对 你（当时 HP 8/8）造成 4 点伤害"))
                .visibleActorIds(List.of("c_enemy", "c_hero", "c_ally")).build();
        when(digestBuilder.buildAll(combat, outcome)).thenReturn(List.of(allyDigest, enemyDigest));
        when(prompts.loadPrompt("combat_memory.txt")).thenReturn("SYSTEM");
        when(prompts.isEnglish()).thenReturn(false);
        when(actorStore.findById("c_ally")).thenReturn(Optional.of(ally));
        when(actorStore.findById("c_enemy")).thenReturn(Optional.of(enemy));
        when(actorStore.findByKind(ActorKind.INDIVIDUAL)).thenReturn(List.of(ally, enemy, hero, stranger));
        when(validator.checkAgentOutput(any(), any(), anyString(), any())).thenReturn(List.of());
    }

    @Test
    void disabledByDefaultDoesNotCallDigestOrLlm() {
        ReflectionTestUtils.setField(service, "enabled", false);
        assertTrue(service.generate(save, combat, outcome).isEmpty());
        verify(digestBuilder, never()).buildAll(any(), any());
        verify(llm, never()).chat(any(), anyString(), anyString(), anyString());
    }

    @Test
    void generatesTypedDraftsPerAiAndFallsBackOnInvalidOutputs() {
        when(llm.chat(any(), anyString(), eq("SYSTEM"), anyString())).thenAnswer(inv -> {
            String user = inv.getArgument(3, String.class);
            if (user.contains("c_ally")) {
                return "{\"note\":\"阿岚在自己只剩 1/10 HP 时仍治疗了沈砚，我很感激。\",\"emotion\":\"感激\",\"salience\":0.85}";
            }
            return "{\"note\":\"我看见了陌生人。\",\"emotion\":\"困惑\",\"salience\":0.7}";
        });

        List<CombatMemoryDraft> drafts = service.generate(save, combat, outcome);
        assertEquals(1, drafts.size(), "提到摘要外角色的输出应被拒绝并回退确定性模板");
        CombatMemoryDraft draft = drafts.get(0);
        assertEquals("c_ally", draft.actorId());
        assertTrue(draft.note().contains("治疗了沈砚"));
        assertEquals("感激", draft.emotion());
        assertEquals(0.85, draft.salience());
        assertTrue(draft.aiGenerated());
        verify(validator).checkAgentOutput(any(), eq(ally), anyString(), any());
    }

    @Test
    void rejectsUnknownFieldsLeaksBadSalienceAndLlmErrorsWithoutThrowing() {
        // 未允许字段
        when(llm.chat(any(), anyString(), eq("SYSTEM"), anyString()))
                .thenReturn("{\"note\":\"ok note\",\"hp\":0}");
        assertTrue(service.generate(save, combat, outcome).isEmpty());

        // 知识门禁泄露
        when(llm.chat(any(), anyString(), eq("SYSTEM"), anyString()))
                .thenReturn("{\"note\":\"我知道他的秘密\",\"emotion\":\"警惕\",\"salience\":0.7}");
        when(validator.checkAgentOutput(any(), any(), anyString(), any())).thenReturn(List.of("泄露未授权秘密"));
        assertTrue(service.generate(save, combat, outcome).isEmpty());

        // 越界 salience / 非法 JSON / 异常
        when(validator.checkAgentOutput(any(), any(), anyString(), any())).thenReturn(List.of());
        when(llm.chat(any(), anyString(), eq("SYSTEM"), anyString()))
                .thenReturn("{\"note\":\"ok note\",\"emotion\":\"平静\",\"salience\":2}");
        assertTrue(service.generate(save, combat, outcome).isEmpty());
        when(llm.chat(any(), anyString(), eq("SYSTEM"), anyString())).thenReturn("not-json");
        assertTrue(service.generate(save, combat, outcome).isEmpty());
        when(llm.chat(any(), anyString(), eq("SYSTEM"), anyString())).thenThrow(new RuntimeException("timeout"));
        assertTrue(service.generate(save, combat, outcome).isEmpty());
    }

    @Test
    void usesEnglishDigestWhenScenarioIsEnglish() {
        when(prompts.isEnglish()).thenReturn(true);
        when(llm.chat(any(), anyString(), eq("SYSTEM"), anyString()))
                .thenAnswer(inv -> {
                    String user = inv.getArgument(3, String.class);
                    if (user.contains("Observer actor id: c_ally")) {
                        return "{\"note\":\"I remember being healed.\",\"emotion\":\"grateful\",\"salience\":0.8}";
                    }
                    return "{\"note\":\"I was defeated.\",\"emotion\":\"wary\",\"salience\":0.75}";
                });
        List<CombatMemoryDraft> drafts = service.generate(save, combat, outcome);
        assertEquals(2, drafts.size());
        assertTrue(drafts.get(0).note().contains("healed"));
        assertTrue(drafts.get(1).note().contains("defeated"));
        verify(llm).chat(any(), eq("combat_memory:c_ally"), eq("SYSTEM"), org.mockito.ArgumentMatchers.contains("Observer actor id: c_ally"));
    }
}
