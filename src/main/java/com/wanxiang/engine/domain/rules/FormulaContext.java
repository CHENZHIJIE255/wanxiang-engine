package com.wanxiang.engine.domain.rules;

import java.util.List;

/** 表达式求值上下文：变量与只读查询函数（不能修改游戏状态）。 */
public interface FormulaContext {

    FormulaValue variable(String name);

    default FormulaValue resolve(List<String> path) {
        if (path == null || path.isEmpty()) return null;
        if (path.size() == 1) return variable(path.get(0));
        throw new IllegalArgumentException("Unsupported member access: " + String.join(".", path));
    }

    default boolean hasStatus(String statusId) {
        return false;
    }

    default boolean hasItem(String itemId) {
        return false;
    }

    default int distance(String fromId, String toId) {
        return 0;
    }
}
