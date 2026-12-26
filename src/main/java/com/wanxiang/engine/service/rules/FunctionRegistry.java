package com.wanxiang.engine.service.rules;

import com.wanxiang.engine.domain.rules.FormulaContext;
import com.wanxiang.engine.domain.rules.FormulaValue;
import com.wanxiang.engine.domain.rules.ValueType;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 规则函数白名单注册表；禁止反射/动态脚本调用。 */
@Component
public class FunctionRegistry {

    private final Map<String, FormulaFunction> functions = new LinkedHashMap<>();

    public FunctionRegistry() {
        registerBuiltins();
    }

    public synchronized void register(FormulaFunction function) {
        if (function == null || function.signature() == null) {
            throw new IllegalArgumentException("Function is required");
        }
        String name = function.signature().name();
        if (functions.containsKey(name)) throw new IllegalArgumentException("Duplicate formula function: " + name);
        functions.put(name, function);
    }

    public synchronized Optional<FormulaFunction> find(String name) {
        if (name == null || name.isBlank()) return Optional.empty();
        return Optional.ofNullable(functions.get(name.trim()));
    }

    private void registerBuiltins() {
        register(simple("max", List.of(ValueType.INT, ValueType.INT), ValueType.INT,
                args -> FormulaValue.of(Math.max(intArg(args, 0), intArg(args, 1)))));
        register(simple("min", List.of(ValueType.INT, ValueType.INT), ValueType.INT,
                args -> FormulaValue.of(Math.min(intArg(args, 0), intArg(args, 1)))));
        register(simple("abs", List.of(ValueType.INT), ValueType.INT,
                args -> FormulaValue.of(Math.abs(intArg(args, 0)))));
        register(simple("floor", List.of(ValueType.FLOAT), ValueType.INT,
                args -> FormulaValue.of((int) Math.floor(doubleArg(args, 0)))));
        register(simple("ceil", List.of(ValueType.FLOAT), ValueType.INT,
                args -> FormulaValue.of((int) Math.ceil(doubleArg(args, 0)))));
        register(simple("clamp", List.of(ValueType.INT, ValueType.INT, ValueType.INT), ValueType.INT,
                args -> FormulaValue.of(Math.max(intArg(args, 1), Math.min(intArg(args, 2), intArg(args, 0))))));
        register(simple("hasStatus", List.of(ValueType.STRING), ValueType.BOOL,
                (args, context) -> FormulaValue.of(context.hasStatus(stringArg(args, 0)))));
        register(simple("hasItem", List.of(ValueType.STRING), ValueType.BOOL,
                (args, context) -> FormulaValue.of(context.hasItem(stringArg(args, 0)))));
        register(simple("distance", List.of(ValueType.STRING, ValueType.STRING), ValueType.INT,
                (args, context) -> FormulaValue.of(context.distance(stringArg(args, 0), stringArg(args, 1)))));
    }

    private static FormulaFunction simple(String name, List<ValueType> params, ValueType returnType,
                                          java.util.function.Function<List<FormulaValue>, FormulaValue> fn) {
        return new FormulaFunction() {
            private final FunctionSignature signature = new FunctionSignature(name, params, returnType);

            @Override
            public FunctionSignature signature() {
                return signature;
            }

            @Override
            public FormulaValue apply(List<FormulaValue> args, FormulaContext context) {
                return fn.apply(args);
            }
        };
    }

    private static FormulaFunction simple(String name, List<ValueType> params, ValueType returnType,
                                          java.util.function.BiFunction<List<FormulaValue>, FormulaContext, FormulaValue> fn) {
        return new FormulaFunction() {
            private final FunctionSignature signature = new FunctionSignature(name, params, returnType);

            @Override
            public FunctionSignature signature() {
                return signature;
            }

            @Override
            public FormulaValue apply(List<FormulaValue> args, FormulaContext context) {
                return fn.apply(args, context);
            }
        };
    }

    private static int intArg(List<FormulaValue> args, int index) {
        FormulaValue value = args.get(index);
        if (value instanceof FormulaValue.IntValue i) return i.value();
        throw new IllegalArgumentException("Expected INT argument at index " + index);
    }

    private static double doubleArg(List<FormulaValue> args, int index) {
        FormulaValue value = args.get(index);
        if (value instanceof FormulaValue.FloatValue f) return f.value();
        if (value instanceof FormulaValue.IntValue i) return i.value();
        throw new IllegalArgumentException("Expected numeric argument at index " + index);
    }

    private static String stringArg(List<FormulaValue> args, int index) {
        FormulaValue value = args.get(index);
        if (value instanceof FormulaValue.StringValue s) return s.value();
        throw new IllegalArgumentException("Expected STRING argument at index " + index);
    }
}
