package com.wanxiang.engine.domain.rules;

import java.util.List;

/** 规则表达式纯 Java AST；由 ANTLR parser 编译得到，运行时不依赖 parser。 */
public sealed interface FormulaAst
        permits FormulaAst.NumberLiteral, FormulaAst.StringLiteral, FormulaAst.BoolLiteral,
                FormulaAst.DiceLiteral, FormulaAst.Variable, FormulaAst.MemberAccess,
                FormulaAst.Unary, FormulaAst.Binary, FormulaAst.FunctionCall,
                FormulaAst.All, FormulaAst.Any, FormulaAst.Not {

    record NumberLiteral(String literal) implements FormulaAst {
        public NumberLiteral {
            if (literal == null || literal.isBlank()) throw new IllegalArgumentException("number literal is required");
            literal = literal.trim();
        }
    }

    record StringLiteral(String value) implements FormulaAst {
        public StringLiteral {
            value = value == null ? "" : value;
        }
    }

    record BoolLiteral(boolean value) implements FormulaAst {
    }

    record DiceLiteral(int diceCount, int sides) implements FormulaAst {
        public DiceLiteral {
            DiceExpression expr = new DiceExpression(diceCount, sides, 0);
            diceCount = expr.diceCount();
            sides = expr.sides();
        }
    }

    record Variable(String name) implements FormulaAst {
        public Variable {
            if (name == null || name.isBlank()) throw new IllegalArgumentException("variable name is required");
            name = name.trim();
        }
    }

    record MemberAccess(List<String> path) implements FormulaAst {
        public MemberAccess {
            if (path == null || path.isEmpty()) throw new IllegalArgumentException("member path is required");
            path = List.copyOf(path);
        }

        public String joined() {
            return String.join(".", path);
        }
    }

    record Unary(String op, FormulaAst operand) implements FormulaAst {
        public Unary {
            if (!"-".equals(op) && !"!".equals(op)) throw new IllegalArgumentException("Unsupported unary op: " + op);
            if (operand == null) throw new IllegalArgumentException("operand is required");
        }
    }

    record Binary(FormulaAst left, String op, FormulaAst right) implements FormulaAst {
        public Binary {
            if (left == null || right == null) throw new IllegalArgumentException("binary operands are required");
            if (op == null || op.isBlank()) throw new IllegalArgumentException("binary op is required");
        }
    }

    record FunctionCall(String name, List<FormulaAst> args) implements FormulaAst {
        public FunctionCall {
            if (name == null || name.isBlank()) throw new IllegalArgumentException("function name is required");
            name = name.trim();
            args = args == null ? List.of() : List.copyOf(args);
        }
    }

    record All(List<FormulaAst> children) implements FormulaAst {
        public All {
            children = children == null ? List.of() : List.copyOf(children);
        }
    }

    record Any(List<FormulaAst> children) implements FormulaAst {
        public Any {
            children = children == null ? List.of() : List.copyOf(children);
        }
    }

    record Not(FormulaAst child) implements FormulaAst {
        public Not {
            if (child == null) throw new IllegalArgumentException("child is required");
        }
    }
}
