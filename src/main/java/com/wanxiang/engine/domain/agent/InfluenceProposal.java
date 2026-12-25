package com.wanxiang.engine.domain.agent;

import java.util.ArrayList;
import java.util.List;

/** 角色 Agent 提出的劝说提案；target 为解析态原始目标，targetId/targetName 为闸门校验后的规范目标。 */
public record InfluenceProposal(
        String target,
        String targetId,
        String targetName,
        String topic,
        String argument,
        String offer,
        String suggestedGoal,
        List<String> suggestedSteps,
        String evidence) {
    public InfluenceProposal {
        target = blankToNull(target);
        targetId = blankToNull(targetId);
        targetName = blankToNull(targetName);
        topic = blankToNull(topic);
        argument = blankToNull(argument);
        offer = blankToNull(offer);
        suggestedGoal = blankToNull(suggestedGoal);
        suggestedSteps = copySteps(suggestedSteps);
        evidence = blankToNull(evidence);
    }

    public InfluenceProposal(String target, String topic, String argument, String offer,
                             String suggestedGoal, List<String> suggestedSteps, String evidence) {
        this(target, null, null, topic, argument, offer, suggestedGoal, suggestedSteps, evidence);
    }

    private static String blankToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static List<String> copySteps(List<String> values) {
        if (values == null || values.isEmpty()) return null;
        List<String> out = new ArrayList<>();
        for (String value : values) {
            String step = blankToNull(value);
            if (step != null) out.add(step);
        }
        return out.isEmpty() ? null : List.copyOf(out);
    }
}
