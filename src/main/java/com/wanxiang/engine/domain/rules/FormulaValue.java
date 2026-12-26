package com.wanxiang.engine.domain.rules;

/** 规则表达式求值后的 typed 值；禁止用裸 Object/Map 在规则层传递。 */
public sealed interface FormulaValue
        permits FormulaValue.IntValue, FormulaValue.FloatValue, FormulaValue.StringValue, FormulaValue.BoolValue {

    ValueType type();

    record IntValue(int value) implements FormulaValue {
        public ValueType type() { return ValueType.INT; }
    }

    record FloatValue(double value) implements FormulaValue {
        public ValueType type() { return ValueType.FLOAT; }
    }

    record StringValue(String value) implements FormulaValue {
        public StringValue {
            value = value == null ? "" : value;
        }
        public ValueType type() { return ValueType.STRING; }
    }

    record BoolValue(boolean value) implements FormulaValue {
        public ValueType type() { return ValueType.BOOL; }
    }

    static FormulaValue of(int value) { return new IntValue(value); }
    static FormulaValue of(double value) { return new FloatValue(value); }
    static FormulaValue of(String value) { return new StringValue(value); }
    static FormulaValue of(boolean value) { return new BoolValue(value); }
}
