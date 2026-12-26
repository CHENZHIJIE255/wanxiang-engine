package com.wanxiang.engine.domain.rules;

/** 表达式求值上下文：变量与只读查询函数（不能修改游戏状态）。 */
public interface FormulaContext {

    FormulaValue variable(String name);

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
