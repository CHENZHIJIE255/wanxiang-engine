package com.wanxiang.engine.domain.combat;

/** 开战时参战角色与阵营设置；HP/状态/属性由引擎从角色长期数据读取。 */
public record CombatantSetup(String actorId, String side) {
    public CombatantSetup {
        if (actorId == null || actorId.isBlank()) throw new IllegalArgumentException("actorId is required");
        actorId = actorId.trim();
        if (side == null || side.isBlank()) throw new IllegalArgumentException("side is required");
        side = side.trim();
    }
}
