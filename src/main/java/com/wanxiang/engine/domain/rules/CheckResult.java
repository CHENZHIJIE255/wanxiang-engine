package com.wanxiang.engine.domain.rules;

import java.util.List;

/** 一次服务端检定的确定性结果；可写入 checkLog 并供叙事引用。 */
public record CheckResult(
        String actorId,
        String attribute,
        String reason,
        String formula,
        List<Integer> rolls,
        int modifier,
        int total,
        int dc,
        boolean success,
        int margin
) {
    public CheckResult {
        actorId = actorId == null ? "" : actorId.trim();
        attribute = attribute == null ? "" : attribute.trim();
        reason = reason == null ? "" : reason.trim();
        formula = formula == null ? "" : formula;
        rolls = rolls == null ? List.of() : List.copyOf(rolls);
    }
}
