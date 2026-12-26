package com.wanxiang.engine.service.rules;

import com.wanxiang.engine.domain.rules.FormulaAst;
import com.wanxiang.engine.domain.rules.FormulaContext;
import com.wanxiang.engine.domain.rules.FormulaValue;
import com.wanxiang.engine.domain.rules.ValueType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.random.RandomGenerator;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RuleFormulaDslTest {

    private RuleFormulaCompiler compiler;
    private FunctionRegistry registry;
    private FormulaEvaluator evaluator;
    private RandomGenerator random;
    private final Map<String, FormulaValue> variables = new LinkedHashMap<>();
    private final Map<String, ValueType> variableTypes = new LinkedHashMap<>();
    private final FormulaContext context = new FormulaContext() {
        @Override
        public FormulaValue variable(String name) {
            return variables.get(name);
        }

        @Override
        public boolean hasStatus(String statusId) {
            return "prone".equals(statusId);
        }

        @Override
        public boolean hasItem(String itemId) {
            return "rope".equals(itemId);
        }

        @Override
        public int distance(String fromId, String toId) {
            return "self".equals(fromId) && "target".equals(toId) ? 2 : 0;
        }
    };

    @BeforeEach
    void setUp() {
        compiler = new RuleFormulaCompiler();
        registry = new FunctionRegistry();
        random = mock(RandomGenerator.class);
        evaluator = new FormulaEvaluator(registry, new DiceRoller(random));

        variables.put("level", FormulaValue.of(7));
        variables.put("name", FormulaValue.of("player"));
        variables.put("hp", FormulaValue.of(60));
        variables.put("ammo", FormulaValue.of(0));
        variables.put("magical", FormulaValue.of(3));
        variableTypes.put("level", ValueType.INT);
        variableTypes.put("name", ValueType.STRING);
        variableTypes.put("hp", ValueType.INT);
        variableTypes.put("ammo", ValueType.INT);
        variableTypes.put("magical", ValueType.INT);
    }

    @Test
    void parsesAndEvaluatesNestedConditionWithAllAnyAndStrings() {
        FormulaAst ast = compiler.parse("""
                all(
                  level > 5,
                  name == "player",
                  hp > 50,
                  any(ammo > 1, magical > 5)
                )
                """);
        assertEquals(ValueType.BOOL, RuleFormulaTypeChecker.check(ast, variableTypes, registry));
        assertFalse(evaluator.evaluateBoolean(ast, context));

        variables.put("ammo", FormulaValue.of(2));
        assertTrue(evaluator.evaluateBoolean(ast, context));

        variables.put("name", FormulaValue.of("enemy"));
        assertFalse(evaluator.evaluateBoolean(ast, context));
        assertFalse(evaluator.evaluateBoolean(compiler.parse("not(name == \"enemy\")"), context));
        assertTrue(evaluator.evaluateBoolean(compiler.parse("name != \"player\" && hp >= 60"), context));
    }

    @Test
    void supportsArithmeticFunctionsAndDice() {
        when(random.nextInt(6)).thenReturn(3);
        FormulaAst ast = compiler.parse("(1d6 + 2) * level");
        assertEquals(ValueType.INT, RuleFormulaTypeChecker.check(ast, variableTypes, registry));
        assertEquals(FormulaValue.of(42), evaluator.evaluate(ast, context));

        assertEquals(FormulaValue.of(3), evaluator.evaluate(compiler.parse("floor(level / 2)"), context));
        assertEquals(FormulaValue.of(10), evaluator.evaluate(compiler.parse("clamp(12, 0, 10)"), context));
        assertEquals(FormulaValue.of(10), evaluator.evaluate(compiler.parse("max(level, 10)"), context));
        assertEquals(FormulaValue.of(2), evaluator.evaluate(compiler.parse("min(level, 2)"), context));
        assertEquals(FormulaValue.of(3), evaluator.evaluate(compiler.parse("abs(-3)"), context));
        assertEquals(FormulaValue.of(4), evaluator.evaluate(compiler.parse("ceil(level / 2)"), context));
    }

    @Test
    void supportsContextFunctionsAndLogicalKeywords() {
        assertTrue(evaluator.evaluateBoolean(compiler.parse("hasStatus(\"prone\") && hasItem(\"rope\")"), context));
        assertFalse(evaluator.evaluateBoolean(compiler.parse("hasItem(\"key\")"), context));
        assertTrue(evaluator.evaluateBoolean(compiler.parse("distance(\"self\", \"target\") == 2"), context));
        assertTrue(evaluator.evaluateBoolean(compiler.parse("all()"), context));
        assertFalse(evaluator.evaluateBoolean(compiler.parse("any()"), context));
        assertTrue(evaluator.evaluateBoolean(compiler.parse("!false || (level > 5 && true)"), context));
    }

    @Test
    void rejectsSyntaxErrorsUnknownVariablesFunctionsAndTypeMismatches() {
        assertThrows(IllegalArgumentException.class, () -> compiler.parse("all(level > )"));
        assertThrows(IllegalArgumentException.class, () -> compiler.parse("1d //"));
        assertThrows(IllegalArgumentException.class, () -> compiler.parse("level > 5 extra"));

        assertThrows(IllegalArgumentException.class, () -> RuleFormulaTypeChecker.check(
                compiler.parse("missing > 1"), variableTypes, registry));
        assertThrows(IllegalArgumentException.class, () -> RuleFormulaTypeChecker.check(
                compiler.parse("unknownFn(1)"), variableTypes, registry));
        assertThrows(IllegalArgumentException.class, () -> RuleFormulaTypeChecker.check(
                compiler.parse("max(level)"), variableTypes, registry));
        assertThrows(IllegalArgumentException.class, () -> RuleFormulaTypeChecker.check(
                compiler.parse("hasStatus(1)"), variableTypes, registry));
        assertThrows(IllegalArgumentException.class, () -> RuleFormulaTypeChecker.check(
                compiler.parse("name > 5"), variableTypes, registry));
        assertThrows(IllegalArgumentException.class, () -> RuleFormulaTypeChecker.check(
                compiler.parse("level ? 1"), variableTypes, registry));

        assertThrows(IllegalArgumentException.class, () -> evaluator.evaluate(
                compiler.parse("level / 0"), context));
        assertThrows(IllegalArgumentException.class, () -> evaluator.evaluate(
                compiler.parse("unknownVar + 1"), context));
    }
}
