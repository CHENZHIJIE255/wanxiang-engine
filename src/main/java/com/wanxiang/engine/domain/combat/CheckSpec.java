package com.wanxiang.engine.domain.combat;

import com.wanxiang.engine.domain.rules.DiceExpression;

/** 行动检定配置：属性、骰子公式、DC、修正与原因。 */
public record CheckSpec(String attribute, String formula, int dc, int modifier, String reason) {
    public CheckSpec {
        if (attribute == null || attribute.isBlank()) throw new IllegalArgumentException("attribute is required");
        attribute = attribute.trim();
        formula = DiceExpression.parse(formula).formula();
        if (modifier < -DiceExpression.MAX_MODIFIER || modifier > DiceExpression.MAX_MODIFIER) {
            throw new IllegalArgumentException("modifier out of range");
        }
        reason = reason == null ? "" : reason.trim();
    }
}
