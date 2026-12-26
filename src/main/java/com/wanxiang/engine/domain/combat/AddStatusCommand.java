package com.wanxiang.engine.domain.combat;

/** 给目标添加状态 id；同状态不重复添加。 */
public record AddStatusCommand(String actorId, String targetId, String statusId) implements CombatCommand {
}
