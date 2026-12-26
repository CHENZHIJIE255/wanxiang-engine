package com.wanxiang.engine.service.combat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.combat.ActionTargetMode;
import com.wanxiang.engine.domain.combat.CombatActionRequest;
import com.wanxiang.engine.domain.combat.CombatLegalAction;
import com.wanxiang.engine.domain.combat.CombatLegalActions;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatantState;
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

class CombatActionLlmSelectorTest {

    private ScenarioPromptService prompts;
    private LlmGateway llm;
    private KnowledgeValidator validator;
    private ActorStore actorStore;
    private CombatActionLlmSelector selector;
    private SaveState save;
    private CombatState state;
    private CombatLegalActions legal;
    private Actor hero;

    @BeforeEach
    void setUp() {
        prompts = mock(ScenarioPromptService.class);
        llm = mock(LlmGateway.class);
        validator = mock(KnowledgeValidator.class);
        actorStore = mock(ActorStore.class);
        selector = new CombatActionLlmSelector(prompts, llm, new ObjectMapper(), validator, actorStore);
        ReflectionTestUtils.setField(selector, "enabled", true);
        save = SaveState.builder().slot("slot1").day(1).hour(8).minute(0).playerId("c_hero")
                .data(new LinkedHashMap<>()).build();
        state = new CombatState("enc_1", 2, List.of("c_hero", "c_enemy"), 0,
                List.of(
                        new CombatantState("c_hero", "沈砚", "allies", 6, 10, List.of()),
                        new CombatantState("c_enemy", "敌人", "enemies", 8, 8, List.of())),
                2, 4L, List.of());
        legal = new CombatLegalActions("c_hero", List.of(
                new CombatLegalAction("basic_attack", "基础攻击", ActionTargetMode.SINGLE_OPPONENT, List.of("c_enemy")),
                new CombatLegalAction("defend", "防御", ActionTargetMode.SELF, List.of())));
        hero = Actor.builder().id("c_hero").name("沈砚").kind(ActorKind.INDIVIDUAL).control(Control.PLAYER)
                .data(new LinkedHashMap<>()).build();
        when(prompts.loadPrompt("combat_action.txt")).thenReturn("SYSTEM");
        when(prompts.isEnglish()).thenReturn(false);
        when(actorStore.findById("c_hero")).thenReturn(Optional.of(hero));
        when(validator.checkAgentOutput(any(), any(), anyString(), any())).thenReturn(List.of());
    }

    @Test
    void choosesLegalActionAndTargetFromLlmJson() {
        when(llm.chat(any(), eq("combat_action:c_hero"), eq("SYSTEM"), anyString()))
                .thenReturn("{\"actionId\":\"basic_attack\",\"targetIds\":[\"c_enemy\"],\"reason\":\"先解决敌人\"}");
        Optional<CombatActionRequest> chosen = selector.choose(save, state, legal);
        assertTrue(chosen.isPresent());
        assertEquals("basic_attack", chosen.get().actionId());
        assertEquals(List.of("c_enemy"), chosen.get().targetIds());
        assertEquals("先解决敌人", chosen.get().reason());
        verify(validator).checkAgentOutput(any(), eq(hero), eq("先解决敌人"), any());
    }

    @Test
    void rejectsIllegalTargetsActionsExtraFieldsAndLeaks() {
        when(llm.chat(any(), eq("combat_action:c_hero"), eq("SYSTEM"), anyString()))
                .thenReturn("{\"actionId\":\"unknown_skill\",\"targetIds\":[\"c_enemy\"]}");
        assertTrue(selector.choose(save, state, legal).isEmpty());

        when(llm.chat(any(), eq("combat_action:c_hero"), eq("SYSTEM"), anyString()))
                .thenReturn("{\"actionId\":\"basic_attack\",\"targetIds\":[\"c_ally\"]}");
        assertTrue(selector.choose(save, state, legal).isEmpty());

        when(llm.chat(any(), eq("combat_action:c_hero"), eq("SYSTEM"), anyString()))
                .thenReturn("{\"actionId\":\"defend\",\"targetIds\":[\"c_enemy\"]}");
        assertTrue(selector.choose(save, state, legal).isEmpty(), "SELF 行动不能带目标");

        when(llm.chat(any(), eq("combat_action:c_hero"), eq("SYSTEM"), anyString()))
                .thenReturn("{\"actionId\":\"basic_attack\",\"targetIds\":[\"c_enemy\"],\"damage\":99}");
        assertTrue(selector.choose(save, state, legal).isEmpty(), "不允许额外伤害字段");

        when(llm.chat(any(), eq("combat_action:c_hero"), eq("SYSTEM"), anyString()))
                .thenReturn("{\"actionId\":\"basic_attack\",\"targetIds\":[\"c_enemy\"],\"reason\":\"泄露秘密\"}");
        when(validator.checkAgentOutput(any(), any(), anyString(), any())).thenReturn(List.of("泄露秘密"));
        assertTrue(selector.choose(save, state, legal).isEmpty());
    }

    @Test
    void disabledOrLlmErrorSkipsWithoutThrowing() {
        ReflectionTestUtils.setField(selector, "enabled", false);
        assertTrue(selector.choose(save, state, legal).isEmpty());
        verify(llm, never()).chat(any(), anyString(), anyString(), anyString());

        ReflectionTestUtils.setField(selector, "enabled", true);
        when(llm.chat(any(), eq("combat_action:c_hero"), eq("SYSTEM"), anyString()))
                .thenThrow(new RuntimeException("timeout"));
        assertTrue(selector.choose(save, state, legal).isEmpty());
    }

    @Test
    void aiServiceFallsBackToDeterministicWhenLlmReturnsNothing() {
        CombatActionCatalog catalog = new CombatActionCatalog();
        com.wanxiang.engine.service.rules.DiceRoller roller = new com.wanxiang.engine.service.rules.DiceRoller(
                mock(java.util.random.RandomGenerator.class));
        CombatActionResolver resolver = new CombatActionResolver(catalog,
                new com.wanxiang.engine.service.rules.CheckService(roller),
                new com.wanxiang.engine.service.rules.FormulaEvaluator(
                        new com.wanxiang.engine.service.rules.FunctionRegistry(), roller),
                new CombatFormulaContextFactory(),
                new com.wanxiang.engine.service.rules.RuleFormulaCompiler());
        CombatActionLlmSelector mockSelector = mock(CombatActionLlmSelector.class);
        when(mockSelector.choose(any(), any(), any())).thenReturn(Optional.of(
                new CombatActionRequest("c_hero", "defend", List.of(), "来自LLM")));
        CombatAiService ai = new CombatAiService(catalog, resolver, mockSelector);
        CombatActionRequest chosen = ai.chooseAction(save, state);
        assertEquals("defend", chosen.actionId());
        assertEquals("来自LLM", chosen.reason());

        when(mockSelector.choose(any(), any(), any())).thenReturn(Optional.empty());
        CombatActionRequest fallback = ai.chooseAction(save, state);
        assertEquals(CombatActionCatalog.BASIC_ATTACK, fallback.actionId());
        assertEquals(List.of("c_enemy"), fallback.targetIds());
    }
}
