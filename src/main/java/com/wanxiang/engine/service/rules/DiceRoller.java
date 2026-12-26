package com.wanxiang.engine.service.rules;

import com.wanxiang.engine.domain.rules.DiceExpression;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/** 服务端骰子随机源；所有检定结果只能由该组件产生，LLM 不可伪造。 */
@Component
public class DiceRoller {

    public record RolledDice(DiceExpression expression, List<Integer> rolls, int total) {
        public RolledDice {
            rolls = rolls == null ? List.of() : List.copyOf(rolls);
        }
    }

    private final RandomGenerator random;

    @Autowired
    public DiceRoller() {
        this(new SecureRandom());
    }

    public DiceRoller(RandomGenerator random) {
        if (random == null) throw new IllegalArgumentException("Random generator is required");
        this.random = random;
    }

    public RolledDice roll(String formula) {
        return roll(DiceExpression.parse(formula));
    }

    public RolledDice roll(DiceExpression expression) {
        if (expression == null) throw new IllegalArgumentException("Dice expression is required");
        List<Integer> rolls = new ArrayList<>(expression.diceCount());
        int sum = 0;
        for (int i = 0; i < expression.diceCount(); i++) {
            int value = random.nextInt(expression.sides()) + 1;
            rolls.add(value);
            sum += value;
        }
        return new RolledDice(expression, rolls, sum + expression.modifier());
    }
}
