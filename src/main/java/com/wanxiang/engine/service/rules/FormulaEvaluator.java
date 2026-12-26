package com.wanxiang.engine.service.rules;

import com.wanxiang.engine.domain.rules.FormulaAst;
import com.wanxiang.engine.domain.rules.FormulaContext;
import com.wanxiang.engine.domain.rules.FormulaValue;
import com.wanxiang.engine.domain.rules.ValueType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/** 规则 AST 求值器：只执行已编译 AST，所有函数来自白名单注册表。 */
@Service
@RequiredArgsConstructor
public class FormulaEvaluator {

    private final FunctionRegistry functions;
    private final DiceRoller diceRoller;

    public FormulaValue evaluate(FormulaAst ast, FormulaContext context) {
        if (ast == null) throw new IllegalArgumentException("Formula AST is required");
        if (context == null) throw new IllegalArgumentException("Formula context is required");
        return eval(ast, context, 0);
    }

    public boolean evaluateBoolean(FormulaAst ast, FormulaContext context) {
        FormulaValue value = evaluate(ast, context);
        if (value instanceof FormulaValue.BoolValue b) return b.value();
        throw new IllegalArgumentException("Formula result is not BOOL: " + value.type());
    }

    private FormulaValue eval(FormulaAst ast, FormulaContext context, int depth) {
        if (depth > 64) throw new IllegalArgumentException("Formula evaluation nesting is too deep");
        if (ast instanceof FormulaAst.NumberLiteral n) {
            return n.literal().contains(".")
                    ? FormulaValue.of(Double.parseDouble(n.literal()))
                    : FormulaValue.of(Integer.parseInt(n.literal()));
        }
        if (ast instanceof FormulaAst.StringLiteral s) return FormulaValue.of(s.value());
        if (ast instanceof FormulaAst.BoolLiteral b) return FormulaValue.of(b.value());
        if (ast instanceof FormulaAst.DiceLiteral d) {
            return FormulaValue.of(diceRoller.roll(new com.wanxiang.engine.domain.rules.DiceExpression(
                    d.diceCount(), d.sides(), 0)).total());
        }
        if (ast instanceof FormulaAst.Variable v) {
            FormulaValue value = context.variable(v.name());
            if (value == null) throw new IllegalArgumentException("Unknown variable: " + v.name());
            return value;
        }
        if (ast instanceof FormulaAst.MemberAccess m) {
            FormulaValue value = context.resolve(m.path());
            if (value == null) throw new IllegalArgumentException("Unknown variable: " + m.joined());
            return value;
        }
        if (ast instanceof FormulaAst.Unary u) {
            FormulaValue operand = eval(u.operand(), context, depth + 1);
            if ("-".equals(u.op())) {
                if (operand instanceof FormulaValue.IntValue i) return FormulaValue.of(-i.value());
                if (operand instanceof FormulaValue.FloatValue f) return FormulaValue.of(-f.value());
                throw new IllegalArgumentException("Unary - requires numeric operand");
            }
            if ("!".equals(u.op())) {
                if (operand instanceof FormulaValue.BoolValue b) return FormulaValue.of(!b.value());
                throw new IllegalArgumentException("Unary ! requires BOOL operand");
            }
            throw new IllegalArgumentException("Unsupported unary op: " + u.op());
        }
        if (ast instanceof FormulaAst.Binary b) {
            if ("&&".equals(b.op())) {
                if (!asBool(eval(b.left(), context, depth + 1), "&& left")) return FormulaValue.of(false);
                return FormulaValue.of(asBool(eval(b.right(), context, depth + 1), "&& right"));
            }
            if ("||".equals(b.op())) {
                if (asBool(eval(b.left(), context, depth + 1), "|| left")) return FormulaValue.of(true);
                return FormulaValue.of(asBool(eval(b.right(), context, depth + 1), "|| right"));
            }
            FormulaValue left = eval(b.left(), context, depth + 1);
            FormulaValue right = eval(b.right(), context, depth + 1);
            return binary(b.op(), left, right);
        }
        if (ast instanceof FormulaAst.FunctionCall call) {
            FormulaFunction fn = functions.find(call.name())
                    .orElseThrow(() -> new IllegalArgumentException("Unknown function: " + call.name()));
            List<FormulaValue> args = new ArrayList<>();
            for (FormulaAst arg : call.args()) args.add(eval(arg, context, depth + 1));
            return fn.apply(args, context);
        }
        if (ast instanceof FormulaAst.All all) {
            for (FormulaAst child : all.children()) {
                if (!asBool(eval(child, context, depth + 1), "all() child")) return FormulaValue.of(false);
            }
            return FormulaValue.of(true);
        }
        if (ast instanceof FormulaAst.Any any) {
            for (FormulaAst child : any.children()) {
                if (asBool(eval(child, context, depth + 1), "any() child")) return FormulaValue.of(true);
            }
            return FormulaValue.of(false);
        }
        if (ast instanceof FormulaAst.Not not) {
            return FormulaValue.of(!asBool(eval(not.child(), context, depth + 1), "not() child"));
        }
        throw new IllegalArgumentException("Unsupported formula AST node: " + ast);
    }

    private FormulaValue binary(String op, FormulaValue left, FormulaValue right) {
        if (">".equals(op) || ">=".equals(op) || "<".equals(op) || "<=".equals(op)) {
            double l = asNumber(left, op + " left");
            double r = asNumber(right, op + " right");
            boolean result = switch (op) {
                case ">" -> l > r;
                case ">=" -> l >= r;
                case "<" -> l < r;
                case "<=" -> l <= r;
                default -> false;
            };
            return FormulaValue.of(result);
        }
        if ("==".equals(op) || "!=".equals(op)) {
            boolean equal;
            if (isNumeric(left) && isNumeric(right)) {
                equal = Double.compare(asNumber(left, "=="), asNumber(right, "==")) == 0;
            } else if (left instanceof FormulaValue.StringValue a && right instanceof FormulaValue.StringValue b) {
                equal = a.value().equals(b.value());
            } else if (left instanceof FormulaValue.BoolValue a && right instanceof FormulaValue.BoolValue b) {
                equal = a.value() == b.value();
            } else {
                throw new IllegalArgumentException("Cannot compare " + left.type() + " and " + right.type());
            }
            return FormulaValue.of("==".equals(op) ? equal : !equal);
        }
        if ("+".equals(op) || "-".equals(op) || "*".equals(op) || "/".equals(op)) {
            if ("/".equals(op)) {
                double r = asNumber(right, "division right");
                if (r == 0.0) throw new IllegalArgumentException("Division by zero");
                return FormulaValue.of(asNumber(left, "division left") / r);
            }
            if (left instanceof FormulaValue.IntValue a && right instanceof FormulaValue.IntValue b) {
                int value = switch (op) {
                    case "+" -> a.value() + b.value();
                    case "-" -> a.value() - b.value();
                    case "*" -> a.value() * b.value();
                    default -> 0;
                };
                return FormulaValue.of(value);
            }
            double l = asNumber(left, op + " left");
            double r = asNumber(right, op + " right");
            double value = switch (op) {
                case "+" -> l + r;
                case "-" -> l - r;
                case "*" -> l * r;
                default -> 0;
            };
            return FormulaValue.of(value);
        }
        throw new IllegalArgumentException("Unsupported binary operator: " + op);
    }

    private static boolean isNumeric(FormulaValue value) {
        return value.type() == ValueType.INT || value.type() == ValueType.FLOAT;
    }

    private static double asNumber(FormulaValue value, String context) {
        if (value instanceof FormulaValue.IntValue i) return i.value();
        if (value instanceof FormulaValue.FloatValue f) return f.value();
        throw new IllegalArgumentException(context + " requires numeric value, got " + value.type());
    }

    private static boolean asBool(FormulaValue value, String context) {
        if (value instanceof FormulaValue.BoolValue b) return b.value();
        throw new IllegalArgumentException(context + " requires BOOL value, got " + value.type());
    }
}
