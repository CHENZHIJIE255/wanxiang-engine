package com.wanxiang.engine.domain.agent;

import java.util.ArrayList;
import java.util.List;

/** 目标角色对既有提案的回应；proposalId/decision 必填，接受时携带目标修改动作与步骤。 */
public record GoalUpdate(
        String proposalId,
        String decision,
        String goalAction,
        String goalId,
        String newGoal,
        List<String> steps,
        String condition,
        String reason) {
    public GoalUpdate {
        proposalId = blankToNull(proposalId);
        decision = blankToNull(decision);
        goalAction = blankToNull(goalAction);
        goalId = blankToNull(goalId);
        newGoal = blankToNull(newGoal);
        steps = copySteps(steps);
        condition = blankToNull(condition);
        reason = blankToNull(reason);
    }

    public GoalUpdate(String proposalId, String decision, String goalAction, String goalId,
                      String newGoal, List<String> steps, String condition) {
        this(proposalId, decision, goalAction, goalId, newGoal, steps, condition, null);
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
