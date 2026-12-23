package com.wanxiang.engine.service;

import com.wanxiang.engine.service.prompt.PromptLabels;

import java.util.List;

/** 动态事实文本分类：过滤临时状态，并限制模型追加“门禁规则”类长期事实。 */
public final class FactTextPolicy {

    private static final List<String> EPHEMERAL_MARKERS = List.of(
            PromptLabels.get("turn_state_applier.005"), PromptLabels.get("turn_state_applier.006"), PromptLabels.get("turn_state_applier.007"), PromptLabels.get("turn_state_applier.008"), PromptLabels.get("turn_state_applier.009"), PromptLabels.get("turn_state_applier.010"), PromptLabels.get("turn_state_applier.011"), PromptLabels.get("turn_state_applier.012"), PromptLabels.get("turn_state_applier.013"), PromptLabels.get("turn_state_applier.014"), PromptLabels.get("turn_state_applier.015"),
            PromptLabels.get("turn_state_applier.016"), PromptLabels.get("turn_state_applier.017"), PromptLabels.get("turn_state_applier.018"), PromptLabels.get("turn_state_applier.019"), PromptLabels.get("turn_state_applier.020"), PromptLabels.get("turn_state_applier.021"), PromptLabels.get("turn_state_applier.022"));

    private static final List<String> RULE_LIKE_MARKERS = List.of(
            PromptLabels.get("turn_state_applier.023"), PromptLabels.get("turn_state_applier.024"), PromptLabels.get("turn_state_applier.025"), PromptLabels.get("turn_state_applier.026"), PromptLabels.get("turn_state_applier.027"), PromptLabels.get("turn_state_applier.028"), PromptLabels.get("turn_state_applier.029"), PromptLabels.get("turn_state_applier.030"), PromptLabels.get("turn_state_applier.031"), PromptLabels.get("turn_state_applier.032"),
            PromptLabels.get("turn_state_applier.033"), PromptLabels.get("turn_state_applier.034"), PromptLabels.get("turn_state_applier.035"), PromptLabels.get("turn_state_applier.036"), PromptLabels.get("turn_state_applier.037"), PromptLabels.get("turn_state_applier.038"), PromptLabels.get("turn_state_applier.039"), PromptLabels.get("turn_state_applier.040"), PromptLabels.get("turn_state_applier.041"), PromptLabels.get("turn_state_applier.042"),
            PromptLabels.get("turn_state_applier.043"), PromptLabels.get("turn_state_applier.044"), PromptLabels.get("turn_state_applier.045"), PromptLabels.get("turn_state_applier.046"), PromptLabels.get("turn_state_applier.047"), PromptLabels.get("turn_state_applier.048"), PromptLabels.get("turn_state_applier.049"), PromptLabels.get("turn_state_applier.050"), PromptLabels.get("turn_state_applier.051"), PromptLabels.get("turn_state_applier.052"));

    private FactTextPolicy() {}

    /** 是否是“进行中/待定”的临时状态，而不是长期有效的世界设定（这类内容不应写进 new_facts 长期累积） */
    public static boolean isEphemeralFact(String text) {
        if (text == null) return false;
        for (String marker : EPHEMERAL_MARKERS) if (text.contains(marker)) return true;
        return false;
    }

    /** 是否像“门禁/办事流程规则”（如“须先……才能……”）；防止模型靠追加规则无限卡玩家 */
    public static boolean isRuleLikeFact(String text) {
        if (text == null || text.isBlank()) return false;
        for (String marker : RULE_LIKE_MARKERS) if (text.contains(marker)) return true;
        return false;
    }
}
