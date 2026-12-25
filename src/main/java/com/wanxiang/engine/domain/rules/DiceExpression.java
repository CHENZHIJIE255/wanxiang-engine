package com.wanxiang.engine.domain.rules;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 受限骰子公式：只支持 NdM[+/-K]，禁止任意表达式/eval。 */
public record DiceExpression(int diceCount, int sides, int modifier) {

    public static final int MAX_DICE = 100;
    public static final int MAX_SIDES = 1000;
    public static final int MAX_MODIFIER = 1000;
    private static final Pattern PATTERN = Pattern.compile("^(\\d{1,3})[dD](\\d{1,4})(?:([+-])(\\d{1,4}))?$");

    public DiceExpression {
        if (diceCount < 1 || diceCount > MAX_DICE) {
            throw new IllegalArgumentException("Dice count must be between 1 and " + MAX_DICE);
        }
        if (sides < 1 || sides > MAX_SIDES) {
            throw new IllegalArgumentException("Dice sides must be between 1 and " + MAX_SIDES);
        }
        if (Math.abs(modifier) > MAX_MODIFIER) {
            throw new IllegalArgumentException("Dice modifier must be between -" + MAX_MODIFIER + " and " + MAX_MODIFIER);
        }
    }

    public static DiceExpression parse(String raw) {
        if (raw == null) throw new IllegalArgumentException("Dice formula is required");
        String normalized = raw.trim().replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        Matcher m = PATTERN.matcher(normalized);
        if (!m.matches()) {
            throw new IllegalArgumentException("Invalid dice formula: " + raw);
        }
        int count;
        int side;
        int mod = 0;
        try {
            count = Integer.parseInt(m.group(1));
            side = Integer.parseInt(m.group(2));
            if (m.group(3) != null) {
                int value = Integer.parseInt(m.group(4));
                mod = "-".equals(m.group(3)) ? -value : value;
            }
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid dice formula: " + raw);
        }
        return new DiceExpression(count, side, mod);
    }

    public String formula() {
        StringBuilder sb = new StringBuilder().append(diceCount).append('d').append(sides);
        if (modifier > 0) sb.append('+').append(modifier);
        else if (modifier < 0) sb.append(modifier);
        return sb.toString();
    }
}
