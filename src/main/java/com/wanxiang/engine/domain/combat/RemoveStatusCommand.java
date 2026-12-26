package com.wanxiang.engine.domain.combat;

/** 移除目标的状态 id。 */
public record RemoveStatusCommand(String actorId, String targetId, String statusId) implements CombatCommand {
}
