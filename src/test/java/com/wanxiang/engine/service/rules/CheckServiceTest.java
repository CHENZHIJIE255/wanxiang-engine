package com.wanxiang.engine.service.rules;

import com.wanxiang.engine.domain.rules.DiceExpression;
import org.junit.jupiter.api.Test;

import java.util.random.RandomGenerator;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CheckServiceTest {

    @Test
    void parsesOnlyWhitelistedDiceFormulas() {
        DiceExpression d20 = DiceExpression.parse(" 1D20 ");
        assertEquals(1, d20.diceCount());
        assertEquals(20, d20.sides());
        assertEquals(0, d20.modifier());
        assertEquals("1d20", d20.formula());
        assertEquals("2d6+1", DiceExpression.parse("2d6 + 1").formula());
        assertEquals("3d8-2", DiceExpression.parse("3d8-2").formula());

        assertThrows(IllegalArgumentException.class, () -> DiceExpression.parse(null));
        assertThrows(IllegalArgumentException.class, () -> DiceExpression.parse(""));
        assertThrows(IllegalArgumentException.class, () -> DiceExpression.parse("d20"));
        assertThrows(IllegalArgumentException.class, () -> DiceExpression.parse("1d20*2"));
        assertThrows(IllegalArgumentException.class, () -> DiceExpression.parse("0d20"));
        assertThrows(IllegalArgumentException.class, () -> DiceExpression.parse("1d0"));
        assertThrows(IllegalArgumentException.class, () -> DiceExpression.parse("101d6"));
        assertThrows(IllegalArgumentException.class, () -> DiceExpression.parse("1d1001"));
        assertThrows(IllegalArgumentException.class, () -> DiceExpression.parse("1d20+1001"));
    }

    @Test
    void rollsWithInjectedRandomSourceAndEvaluatesDc() {
        RandomGenerator random = mock(RandomGenerator.class);
        when(random.nextInt(20)).thenReturn(11);
        CheckService service = new CheckService(new DiceRoller(random));

        var result = service.check("c_hero", "stealth", 15, 2, "潜行通过守卫");
        assertEquals("c_hero", result.actorId());
        assertEquals("stealth", result.attribute());
        assertEquals("1d20", result.formula());
        assertEquals(java.util.List.of(12), result.rolls());
        assertEquals(2, result.modifier());
        assertEquals(14, result.total());
        assertFalse(result.success());
        assertEquals(-1, result.margin());
        assertEquals("潜行通过守卫", result.reason());

        when(random.nextInt(6)).thenReturn(2, 5);
        var pooled = service.check("c_hero", "athletics", "2d6+1", 10, 2, "攀爬");
        assertEquals(java.util.List.of(3, 6), pooled.rolls());
        assertEquals(12, pooled.total());
        assertTrue(pooled.success());
        assertEquals(2, pooled.margin());
        assertEquals("2d6+1", pooled.formula());
    }

    @Test
    void rejectsMissingActorOrAttribute() {
        RandomGenerator random = mock(RandomGenerator.class);
        CheckService service = new CheckService(new DiceRoller(random));
        assertThrows(IllegalArgumentException.class, () -> service.check("", "stealth", 10, 0, "x"));
        assertThrows(IllegalArgumentException.class, () -> service.check("c_hero", " ", 10, 0, "x"));
    }
}
