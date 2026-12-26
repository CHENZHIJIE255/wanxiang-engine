package com.wanxiang.engine.domain.combat;

/** 可发起/参与战斗的玩家可见候选角色。 */
public record CombatCandidate(
        String actorId,
        String name,
        boolean player,
        boolean onScene,
        boolean inParty
) {
    public CombatCandidate {
        if (actorId == null || actorId.isBlank()) throw new IllegalArgumentException("actorId is required");
        actorId = actorId.trim();
        if (name == null || name.isBlank()) name = actorId;
        else name = name.trim();
    }
}
