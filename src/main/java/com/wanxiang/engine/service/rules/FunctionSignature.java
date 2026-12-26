package com.wanxiang.engine.service.rules;

import com.wanxiang.engine.domain.rules.ValueType;

import java.util.List;

/** 规则函数静态签名，用于编译期参数/返回类型校验。 */
public record FunctionSignature(String name, List<ValueType> parameterTypes, ValueType returnType) {
    public FunctionSignature {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("function name is required");
        name = name.trim();
        parameterTypes = parameterTypes == null ? List.of() : List.copyOf(parameterTypes);
        if (returnType == null) throw new IllegalArgumentException("return type is required");
    }
}
