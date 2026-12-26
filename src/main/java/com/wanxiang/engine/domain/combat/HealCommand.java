package com.wanxiang.engine.domain.combat;

/** 治疗目标，HP 不超过 maxHp。 */
public record HealCommand(String actorId, String targetId, int amount) implements CombatCommand {
}
