package com.wanxiang.engine.domain.combat;

/** 战斗行动检定的结构化结果（供日志、事件与 AI 记忆使用）。 */
public record CombatCheckOutcome(
        String attribute,
        boolean success,
        int total,
        int dc,
        int margin
) {
    public CombatCheckOutcome {
        attribute = attribute == null ? "" : attribute.trim();
    }
}
