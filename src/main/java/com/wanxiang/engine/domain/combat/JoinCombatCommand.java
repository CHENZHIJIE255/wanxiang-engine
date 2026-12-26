package com.wanxiang.engine.domain.combat;

/** 中途加入战斗：追加战斗者与 turnOrder 末尾，不改变当前行动者/round。 */
public record JoinCombatCommand(CombatantState combatant) implements CombatCommand {
}
