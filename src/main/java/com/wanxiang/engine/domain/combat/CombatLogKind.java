package com.wanxiang.engine.domain.combat;

/** 战斗内部状态转换日志类型。 */
public enum CombatLogKind {
    ACTION,
    CHECK,
    DAMAGE,
    HEAL,
    STATUS_ADD,
    STATUS_REMOVE,
    JOIN,
    TURN_ADVANCE
}
