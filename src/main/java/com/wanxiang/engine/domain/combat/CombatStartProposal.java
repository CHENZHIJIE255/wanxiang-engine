package com.wanxiang.engine.domain.combat;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 玩家/AI 发起战斗的 typed 提案；只描述谁攻击谁，不携带数值结算结果。 */
public record CombatStartProposal(
        String initiatorId,
        List<String> targetIds,
        List<String> initiatorAllyIds,
        List<String> targetAllyIds,
        String reason
) {
    public CombatStartProposal {
        if (initiatorId == null || initiatorId.isBlank()) {
            throw new IllegalArgumentException("initiatorId is required");
        }
        initiatorId = initiatorId.trim();
        targetIds = normalize(targetIds);
        initiatorAllyIds = normalize(initiatorAllyIds);
        targetAllyIds = normalize(targetAllyIds);
        if (targetIds.isEmpty()) throw new IllegalArgumentException("At least one target is required");
        reason = reason == null ? "" : reason.trim();

        Set<String> seen = new LinkedHashSet<>();
        if (!seen.add(initiatorId)) throw new IllegalArgumentException("Duplicate combatant: " + initiatorId);
        for (String id : targetIds) {
            if (!seen.add(id)) throw new IllegalArgumentException("Duplicate combatant: " + id);
        }
        for (String id : initiatorAllyIds) {
            if (!seen.add(id)) throw new IllegalArgumentException("Duplicate combatant: " + id);
        }
        for (String id : targetAllyIds) {
            if (!seen.add(id)) throw new IllegalArgumentException("Duplicate combatant: " + id);
        }
    }

    public List<CombatantSetup> toSetups() {
        List<CombatantSetup> setups = new ArrayList<>();
        setups.add(new CombatantSetup(initiatorId, "initiator"));
        for (String target : targetIds) setups.add(new CombatantSetup(target, "target"));
        for (String ally : initiatorAllyIds) setups.add(new CombatantSetup(ally, "initiator"));
        for (String ally : targetAllyIds) setups.add(new CombatantSetup(ally, "target"));
        return setups;
    }

    private static List<String> normalize(List<String> values) {
        if (values == null || values.isEmpty()) return List.of();
        List<String> out = new ArrayList<>();
        for (String value : values) {
            if (value == null || value.isBlank()) continue;
            String id = value.trim();
            if (!out.contains(id)) out.add(id);
        }
        return List.copyOf(out);
    }
}
