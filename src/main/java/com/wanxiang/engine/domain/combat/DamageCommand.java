package com.wanxiang.engine.domain.combat;

/** 对目标造成伤害的内部转换；HP 归零不自动等于死亡。 */
public record DamageCommand(String actorId, String targetId, int amount) implements CombatCommand {
}
