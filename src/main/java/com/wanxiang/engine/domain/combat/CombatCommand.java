package com.wanxiang.engine.domain.combat;

/** 战斗内部状态机的 typed 指令；只通过 CombatStateMachine 转为不可变状态。 */
public sealed interface CombatCommand
        permits DamageCommand, HealCommand, AddStatusCommand, RemoveStatusCommand, JoinCombatCommand, AdvanceTurnCommand {
}
