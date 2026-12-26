package com.wanxiang.engine.service.rules;

import com.wanxiang.engine.domain.rules.FormulaAst;
import com.wanxiang.engine.parser.RuleFormulaBaseVisitor;
import com.wanxiang.engine.parser.RuleFormulaLexer;
import com.wanxiang.engine.parser.RuleFormulaParser;
import org.antlr.v4.runtime.BaseErrorListener;
import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.RecognitionException;
import org.antlr.v4.runtime.Recognizer;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/** 规则 DSL 编译器：ANTLR parse tree → 纯 Java FormulaAst，不保留 parser 依赖；按公式文本缓存编译结果。 */
@Service
public class RuleFormulaCompiler {

    private final ConcurrentHashMap<String, FormulaAst> cache = new ConcurrentHashMap<>();

    public FormulaAst parse(String formula) {
        if (formula == null || formula.isBlank()) throw new IllegalArgumentException("Formula is required");
        String key = formula.trim();
        return cache.computeIfAbsent(key, this::parseUncached);
    }

    private FormulaAst parseUncached(String formula) {
        RuleFormulaLexer lexer = new RuleFormulaLexer(CharStreams.fromString(formula));
        CommonTokenStream tokens = new CommonTokenStream(lexer);
        RuleFormulaParser parser = new RuleFormulaParser(tokens);
        List<String> errors = new ArrayList<>();
        BaseErrorListener listener = new BaseErrorListener() {
            @Override
            public void syntaxError(Recognizer<?, ?> recognizer, Object offendingSymbol, int line,
                                    int charPositionInLine, String msg, RecognitionException e) {
                errors.add("line " + line + ":" + charPositionInLine + " " + msg);
            }
        };
        lexer.removeErrorListeners();
        parser.removeErrorListeners();
        lexer.addErrorListener(listener);
        parser.addErrorListener(listener);
        RuleFormulaParser.FormulaContext tree;
        try {
            tree = parser.formula();
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Invalid formula: " + e.getMessage(), e);
        }
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException("Invalid formula: " + String.join("; ", errors));
        }
        FormulaAst ast = new AstBuilder().visit(tree);
        if (ast == null) throw new IllegalArgumentException("Invalid formula: empty parse tree");
        return ast;
    }

    private static final class AstBuilder extends RuleFormulaBaseVisitor<FormulaAst> {

        @Override
        public FormulaAst visitFormula(RuleFormulaParser.FormulaContext ctx) {
            return visit(ctx.expr());
        }

        @Override
        public FormulaAst visitExpr(RuleFormulaParser.ExprContext ctx) {
            return visit(ctx.orExpr());
        }

        @Override
        public FormulaAst visitOrExpr(RuleFormulaParser.OrExprContext ctx) {
            FormulaAst result = visit(ctx.andExpr(0));
            for (int i = 1; i < ctx.andExpr().size(); i++) {
                result = new FormulaAst.Binary(result, "||", visit(ctx.andExpr(i)));
            }
            return result;
        }

        @Override
        public FormulaAst visitAndExpr(RuleFormulaParser.AndExprContext ctx) {
            FormulaAst result = visit(ctx.comparison(0));
            for (int i = 1; i < ctx.comparison().size(); i++) {
                result = new FormulaAst.Binary(result, "&&", visit(ctx.comparison(i)));
            }
            return result;
        }

        @Override
        public FormulaAst visitComparison(RuleFormulaParser.ComparisonContext ctx) {
            FormulaAst left = visit(ctx.additive(0));
            if (ctx.COMP_OP() == null) return left;
            FormulaAst right = visit(ctx.additive(1));
            return new FormulaAst.Binary(left, ctx.COMP_OP().getText(), right);
        }

        @Override
        public FormulaAst visitAdditive(RuleFormulaParser.AdditiveContext ctx) {
            FormulaAst result = visit(ctx.multiplicative(0));
            int termIndex = 1;
            for (int i = 1; i < ctx.getChildCount(); i += 2) {
                String op = ctx.getChild(i).getText();
                result = new FormulaAst.Binary(result, op, visit(ctx.multiplicative(termIndex++)));
            }
            return result;
        }

        @Override
        public FormulaAst visitMultiplicative(RuleFormulaParser.MultiplicativeContext ctx) {
            FormulaAst result = visit(ctx.unary(0));
            int termIndex = 1;
            for (int i = 1; i < ctx.getChildCount(); i += 2) {
                String op = ctx.getChild(i).getText();
                result = new FormulaAst.Binary(result, op, visit(ctx.unary(termIndex++)));
            }
            return result;
        }

        @Override
        public FormulaAst visitUnary(RuleFormulaParser.UnaryContext ctx) {
            if (ctx.getChildCount() == 2) {
                String op = ctx.getChild(0).getText();
                return new FormulaAst.Unary(op, visit(ctx.unary()));
            }
            return visit(ctx.primary());
        }

        @Override
        public FormulaAst visitPrimary(RuleFormulaParser.PrimaryContext ctx) {
            if (ctx.ALL() != null) return new FormulaAst.All(visitArgs(ctx));
            if (ctx.ANY() != null) return new FormulaAst.Any(visitArgs(ctx));
            if (ctx.NOT() != null) return new FormulaAst.Not(visit(ctx.expr()));
            if (!ctx.IDENT().isEmpty() && ctx.LPAREN() != null) {
                return new FormulaAst.FunctionCall(ctx.IDENT(0).getText(), visitArgs(ctx));
            }
            if (ctx.LPAREN() != null) return visit(ctx.expr());
            if (ctx.DICE() != null) {
                String text = ctx.DICE().getText().toLowerCase(java.util.Locale.ROOT);
                int d = text.indexOf('d');
                return new FormulaAst.DiceLiteral(Integer.parseInt(text.substring(0, d)),
                        Integer.parseInt(text.substring(d + 1)));
            }
            if (ctx.NUMBER() != null) return new FormulaAst.NumberLiteral(ctx.NUMBER().getText());
            if (ctx.STRING() != null) return new FormulaAst.StringLiteral(unescape(ctx.STRING().getText()));
            if (ctx.BOOL() != null) return new FormulaAst.BoolLiteral(Boolean.parseBoolean(ctx.BOOL().getText()));
            if (!ctx.IDENT().isEmpty()) {
                if (ctx.DOT().isEmpty()) return new FormulaAst.Variable(ctx.IDENT(0).getText());
                List<String> path = new ArrayList<>();
                for (var id : ctx.IDENT()) path.add(id.getText());
                return new FormulaAst.MemberAccess(path);
            }
            throw new IllegalArgumentException("Unsupported formula primary: " + ctx.getText());
        }

        private List<FormulaAst> visitArgs(RuleFormulaParser.PrimaryContext ctx) {
            if (ctx.exprList() == null) return List.of();
            List<FormulaAst> args = new ArrayList<>();
            for (RuleFormulaParser.ExprContext expr : ctx.exprList().expr()) {
                args.add(visit(expr));
            }
            return args;
        }

        private static String unescape(String literal) {
            String inner = literal.length() >= 2 ? literal.substring(1, literal.length() - 1) : "";
            StringBuilder out = new StringBuilder(inner.length());
            for (int i = 0; i < inner.length(); i++) {
                char c = inner.charAt(i);
                if (c == '\\' && i + 1 < inner.length()) {
                    char next = inner.charAt(++i);
                    switch (next) {
                        case 'n' -> out.append('\n');
                        case 't' -> out.append('\t');
                        case 'r' -> out.append('\r');
                        case '"' -> out.append('"');
                        case '\\' -> out.append('\\');
                        default -> out.append(next);
                    }
                } else {
                    out.append(c);
                }
            }
            return out.toString();
        }
    }
}
