package com.wanxiang.engine.service.rules;

import com.wanxiang.engine.domain.rules.FormulaAst;
import com.wanxiang.engine.domain.rules.ValueType;

import java.util.List;
import java.util.Map;

/** 规则表达式静态类型检查：变量表、函数签名、运算符类型必须在编译期通过。 */
public final class RuleFormulaTypeChecker {

    private RuleFormulaTypeChecker() {
    }

    public static ValueType check(FormulaAst ast, Map<String, ValueType> variables, FunctionRegistry registry) {
        if (ast == null) throw new IllegalArgumentException("Formula AST is required");
        if (variables == null) variables = Map.of();
        if (registry == null) throw new IllegalArgumentException("Function registry is required");
        return check(ast, variables, registry, 0);
    }

    private static ValueType check(FormulaAst ast, Map<String, ValueType> variables,
                                   FunctionRegistry registry, int depth) {
        if (depth > 64) throw new IllegalArgumentException("Formula nesting is too deep");
        if (ast instanceof FormulaAst.NumberLiteral n) {
            checkNumberLiteral(n.literal());
            return n.literal().contains(".") ? ValueType.FLOAT : ValueType.INT;
        }
        if (ast instanceof FormulaAst.StringLiteral) return ValueType.STRING;
        if (ast instanceof FormulaAst.BoolLiteral) return ValueType.BOOL;
        if (ast instanceof FormulaAst.DiceLiteral) return ValueType.INT;
        if (ast instanceof FormulaAst.Variable v) {
            ValueType type = variables.get(v.name());
            if (type == null) throw new IllegalArgumentException("Unknown variable: " + v.name());
            return type;
        }
        if (ast instanceof FormulaAst.MemberAccess m) {
            ValueType type = variables.get(m.joined());
            if (type == null) throw new IllegalArgumentException("Unknown variable: " + m.joined());
            return type;
        }
        if (ast instanceof FormulaAst.Unary u) {
            ValueType operand = check(u.operand(), variables, registry, depth + 1);
            if ("-".equals(u.op())) {
                requireNumeric(operand, "unary -");
                return operand;
            }
            if ("!".equals(u.op())) {
                requireType(operand, ValueType.BOOL, "unary !");
                return ValueType.BOOL;
            }
            throw new IllegalArgumentException("Unsupported unary operator: " + u.op());
        }
        if (ast instanceof FormulaAst.Binary b) {
            ValueType left = check(b.left(), variables, registry, depth + 1);
            ValueType right = check(b.right(), variables, registry, depth + 1);
            return binaryType(b.op(), left, right);
        }
        if (ast instanceof FormulaAst.FunctionCall call) {
            FormulaFunction fn = registry.find(call.name())
                    .orElseThrow(() -> new IllegalArgumentException("Unknown function: " + call.name()));
            FunctionSignature sig = fn.signature();
            List<ValueType> params = sig.parameterTypes();
            if (params.size() != call.args().size()) {
                throw new IllegalArgumentException("Function " + call.name() + " expects " + params.size()
                        + " arguments, got " + call.args().size());
            }
            for (int i = 0; i < params.size(); i++) {
                ValueType actual = check(call.args().get(i), variables, registry, depth + 1);
                requireType(actual, params.get(i), "function " + call.name() + " arg " + i);
            }
            return sig.returnType();
        }
        if (ast instanceof FormulaAst.All all) {
            for (FormulaAst child : all.children()) {
                requireType(check(child, variables, registry, depth + 1), ValueType.BOOL, "all() child");
            }
            return ValueType.BOOL;
        }
        if (ast instanceof FormulaAst.Any any) {
            for (FormulaAst child : any.children()) {
                requireType(check(child, variables, registry, depth + 1), ValueType.BOOL, "any() child");
            }
            return ValueType.BOOL;
        }
        if (ast instanceof FormulaAst.Not not) {
            requireType(check(not.child(), variables, registry, depth + 1), ValueType.BOOL, "not() child");
            return ValueType.BOOL;
        }
        throw new IllegalArgumentException("Unsupported formula AST node: " + ast);
    }

    private static ValueType binaryType(String op, ValueType left, ValueType right) {
        if ("&&".equals(op) || "||".equals(op)) {
            requireType(left, ValueType.BOOL, op + " left");
            requireType(right, ValueType.BOOL, op + " right");
            return ValueType.BOOL;
        }
        if (">".equals(op) || ">=".equals(op) || "<".equals(op) || "<=".equals(op)) {
            requireNumeric(left, op + " left");
            requireNumeric(right, op + " right");
            return ValueType.BOOL;
        }
        if ("==".equals(op) || "!=".equals(op)) {
            boolean numericMixed = isNumeric(left) && isNumeric(right);
            if (left != right && !numericMixed) {
                throw new IllegalArgumentException("Cannot compare " + left + " and " + right);
            }
            return ValueType.BOOL;
        }
        if ("+".equals(op) || "-".equals(op) || "*".equals(op) || "/".equals(op)) {
            requireNumeric(left, op + " left");
            requireNumeric(right, op + " right");
            if ("/".equals(op)) return ValueType.FLOAT;
            return left == ValueType.FLOAT || right == ValueType.FLOAT ? ValueType.FLOAT : ValueType.INT;
        }
        throw new IllegalArgumentException("Unsupported binary operator: " + op);
    }

    private static void checkNumberLiteral(String literal) {
        try {
            if (literal.contains(".")) Double.parseDouble(literal);
            else Integer.parseInt(literal);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid number literal: " + literal);
        }
    }

    private static boolean isNumeric(ValueType type) {
        return type == ValueType.INT || type == ValueType.FLOAT;
    }

    private static void requireNumeric(ValueType type, String context) {
        if (!isNumeric(type)) throw new IllegalArgumentException(context + " requires numeric type, got " + type);
    }

    private static void requireType(ValueType actual, ValueType expected, String context) {
        if (actual != expected) {
            throw new IllegalArgumentException(context + " expects " + expected + ", got " + actual);
        }
    }
}
