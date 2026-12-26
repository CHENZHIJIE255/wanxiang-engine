package com.wanxiang.engine.domain.combat;

import java.util.ArrayList;
import java.util.List;

/** 战斗结束的结构化结果：由引擎根据最终 CombatState 推导，供共享提交使用。 */
public record CombatOutcome(
        String encounterId,
        String winningSideId,
        List<String> survivingSideIds,
        List<String> eliminatedSideIds,
        List<String> activeActorIds,
        List<String> defeatedActorIds,
        int roundNo,
        int elapsedMinutes,
        long revision
) {
    public CombatOutcome {
        encounterId = encounterId == null ? "" : encounterId.trim();
        winningSideId = winningSideId == null ? null : winningSideId.trim();
        survivingSideIds = copy(survivingSideIds);
        eliminatedSideIds = copy(eliminatedSideIds);
        activeActorIds = copy(activeActorIds);
        defeatedActorIds = copy(defeatedActorIds);
    }

    private static List<String> copy(List<String> values) {
        if (values == null || values.isEmpty()) return List.of();
        List<String> out = new ArrayList<>();
        for (String value : values) if (value != null) out.add(value);
        return List.copyOf(out);
    }
}
