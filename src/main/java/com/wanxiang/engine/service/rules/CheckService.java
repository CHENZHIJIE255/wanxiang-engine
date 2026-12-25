package com.wanxiang.engine.service.rules;

import com.wanxiang.engine.domain.rules.CheckResult;
import com.wanxiang.engine.domain.rules.DiceExpression;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 通用检定入口：默认 1d20 + modifier 对 DC，成功条件为 total >= dc。 */
@Service
@RequiredArgsConstructor
public class CheckService {

    public static final String DEFAULT_FORMULA = "1d20";

    private final DiceRoller diceRoller;

    public CheckResult check(String actorId, String attribute, int dc, int modifier, String reason) {
        return check(actorId, attribute, DEFAULT_FORMULA, dc, modifier, reason);
    }

    public CheckResult check(String actorId, String attribute, String formula, int dc, int modifier, String reason) {
        if (actorId == null || actorId.isBlank()) throw new IllegalArgumentException("actorId is required");
        if (attribute == null || attribute.isBlank()) throw new IllegalArgumentException("attribute is required");
        DiceExpression expression = DiceExpression.parse(formula);
        DiceRoller.RolledDice rolled = diceRoller.roll(expression);
        int adjusted = rolled.total() + modifier;
        return new CheckResult(
                actorId, attribute, reason, expression.formula(), rolled.rolls(), modifier,
                adjusted, dc, adjusted >= dc, adjusted - dc);
    }
}
