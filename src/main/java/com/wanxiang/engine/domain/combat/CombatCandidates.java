package com.wanxiang.engine.domain.combat;

import java.util.List;

/** 当前玩家可手动发起战斗的候选列表。 */
public record CombatCandidates(String playerId, List<CombatCandidate> candidates) {
    public CombatCandidates {
        playerId = playerId == null ? "" : playerId.trim();
        candidates = candidates == null ? List.of() : List.copyOf(candidates);
    }
}
