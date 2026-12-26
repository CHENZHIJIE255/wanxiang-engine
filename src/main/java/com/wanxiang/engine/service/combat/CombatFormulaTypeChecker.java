package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.rules.FormulaAst;
import com.wanxiang.engine.domain.rules.ValueType;
import com.wanxiang.engine.service.rules.FunctionRegistry;
import com.wanxiang.engine.service.rules.RuleFormulaCompiler;
import com.wanxiang.engine.service.rules.RuleFormulaTypeChecker;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 战斗公式静态校验：把战斗变量/统计变量映射到类型后交给 RuleFormulaTypeChecker。
 * 条件禁止骰子（合法动作枚举必须确定性）；target.* 仅在存在目标绑定时允许。
 */
public final class CombatFormulaTypeChecker {

    private static final Map<String, ValueType> BUILTIN_TYPES = Map.of(
            "hp", ValueType.INT,
            "maxHp", ValueType.INT,
            "name", ValueType.STRING,
            "side", ValueType.STRING,
            "actorId", ValueType.STRING,
            "round", ValueType.INT,
            "encounterId", ValueType.STRING
    );

    private CombatFormulaTypeChecker() {
    }

    public static FormulaAst compileCondition(String formula, RuleFormulaCompiler compiler,
                                               FunctionRegistry registry, boolean targetAllowed) {
        if (formula == null || formula.isBlank()) return null;
        FormulaAst ast = compiler.parse(formula);
        checkCondition(ast, registry, targetAllowed);
        return ast;
    }

    public static void checkCondition(FormulaAst ast, FunctionRegistry registry, boolean targetAllowed) {
        if (ast == null) throw new IllegalArgumentException("Condition AST is required");
        if (containsDice(ast)) throw new IllegalArgumentException("Dice is not allowed in action condition");
        ValueType type = check(ast, registry, targetAllowed);
        if (type != ValueType.BOOL) {
            throw new IllegalArgumentException("Action condition must return BOOL, got " + type);
        }
    }

    public static FormulaAst compileNumeric(String formula, RuleFormulaCompiler compiler,
                                             FunctionRegistry registry, boolean targetAllowed) {
        if (formula == null || formula.isBlank()) throw new IllegalArgumentException("Numeric formula is required");
        FormulaAst ast = compiler.parse(formula);
        ValueType type = check(ast, registry, targetAllowed);
        if (type != ValueType.INT && type != ValueType.FLOAT) {
            throw new IllegalArgumentException("Numeric formula must return INT or FLOAT, got " + type);
        }
        return ast;
    }

    public static boolean usesTarget(FormulaAst ast) {
        if (ast == null) return false;
        if (ast instanceof FormulaAst.MemberAccess m) {
            return !m.path().isEmpty() && "target".equals(m.path().get(0));
        }
        if (ast instanceof FormulaAst.Unary u) return usesTarget(u.operand());
        if (ast instanceof FormulaAst.Binary b) return usesTarget(b.left()) || usesTarget(b.right());
        if (ast instanceof FormulaAst.FunctionCall c) return c.args().stream().anyMatch(CombatFormulaTypeChecker::usesTarget);
        if (ast instanceof FormulaAst.All a) return a.children().stream().anyMatch(CombatFormulaTypeChecker::usesTarget);
        if (ast instanceof FormulaAst.Any a) return a.children().stream().anyMatch(CombatFormulaTypeChecker::usesTarget);
        if (ast instanceof FormulaAst.Not n) return usesTarget(n.child());
        return false;
    }

    private static ValueType check(FormulaAst ast, FunctionRegistry registry, boolean targetAllowed) {
        if (registry == null) throw new IllegalArgumentException("Function registry is required");
        Map<String, ValueType> variables = new HashMap<>();
        collectVariables(ast, targetAllowed, variables);
        return RuleFormulaTypeChecker.check(ast, variables, registry);
    }

    private static void collectVariables(FormulaAst ast, boolean targetAllowed, Map<String, ValueType> variables) {
        if (ast == null) return;
        if (ast instanceof FormulaAst.Variable v) {
            String name = v.name();
            if ("self".equals(name) || "target".equals(name)) {
                throw new IllegalArgumentException("Member access is required for: " + name);
            }
            variables.putIfAbsent(name, builtinType(name));
            return;
        }
        if (ast instanceof FormulaAst.MemberAccess m) {
            List<String> path = m.path();
            if (path.size() != 2) throw new IllegalArgumentException("Unknown variable: " + m.joined());
            String root = path.get(0);
            if (!"self".equals(root) && !"target".equals(root)) {
                throw new IllegalArgumentException("Unknown variable: " + m.joined());
            }
            if ("target".equals(root) && !targetAllowed) {
                throw new IllegalArgumentException("Target variable is not allowed here: " + m.joined());
            }
            variables.putIfAbsent(m.joined(), builtinType(path.get(1)));
            return;
        }
        if (ast instanceof FormulaAst.Unary u) {
            collectVariables(u.operand(), targetAllowed, variables);
        } else if (ast instanceof FormulaAst.Binary b) {
            collectVariables(b.left(), targetAllowed, variables);
            collectVariables(b.right(), targetAllowed, variables);
        } else if (ast instanceof FormulaAst.FunctionCall c) {
            for (FormulaAst arg : c.args()) collectVariables(arg, targetAllowed, variables);
        } else if (ast instanceof FormulaAst.All a) {
            for (FormulaAst child : a.children()) collectVariables(child, targetAllowed, variables);
        } else if (ast instanceof FormulaAst.Any a) {
            for (FormulaAst child : a.children()) collectVariables(child, targetAllowed, variables);
        } else if (ast instanceof FormulaAst.Not n) {
            collectVariables(n.child(), targetAllowed, variables);
        }
    }

    private static ValueType builtinType(String field) {
        // 未登记的字段视为角色 stats 上的整数属性（CombatFormulaContext 从 StatBlock 取值）。
        return BUILTIN_TYPES.getOrDefault(field, ValueType.INT);
    }

    private static boolean containsDice(FormulaAst ast) {
        if (ast instanceof FormulaAst.DiceLiteral) return true;
        if (ast instanceof FormulaAst.Unary u) return containsDice(u.operand());
        if (ast instanceof FormulaAst.Binary b) return containsDice(b.left()) || containsDice(b.right());
        if (ast instanceof FormulaAst.FunctionCall c) return c.args().stream().anyMatch(CombatFormulaTypeChecker::containsDice);
        if (ast instanceof FormulaAst.All a) return a.children().stream().anyMatch(CombatFormulaTypeChecker::containsDice);
        if (ast instanceof FormulaAst.Any a) return a.children().stream().anyMatch(CombatFormulaTypeChecker::containsDice);
        if (ast instanceof FormulaAst.Not n) return containsDice(n.child());
        return false;
    }
}
