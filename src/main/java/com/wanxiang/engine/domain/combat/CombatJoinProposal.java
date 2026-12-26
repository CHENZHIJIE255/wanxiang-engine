package com.wanxiang.engine.domain.combat;

/** 中途加入战斗的 typed 提案：角色从长期状态读取 HP/状态/属性并加入指定 side。 */
public record CombatJoinProposal(String actorId, String side) {
    public CombatJoinProposal {
        if (actorId == null || actorId.isBlank()) throw new IllegalArgumentException("actorId is required");
        actorId = actorId.trim();
        if (side == null || side.isBlank()) throw new IllegalArgumentException("side is required");
        side = side.trim();
    }
}
