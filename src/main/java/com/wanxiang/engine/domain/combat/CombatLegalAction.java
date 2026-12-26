package com.wanxiang.engine.domain.combat;

import java.util.List;

/**
 * 当前行动者可选的合法行动选项。
 * legalTargetIds 语义：SINGLE_OPPONENT 为可选目标列表（每个目标单独提交）；SELF/ALL_OPPONENTS 为空或受影响目标提示。
 */
public record CombatLegalAction(
        String actionId,
        String name,
        ActionTargetMode targetMode,
        List<String> legalTargetIds
) {
    public CombatLegalAction {
        if (actionId == null || actionId.isBlank()) throw new IllegalArgumentException("actionId is required");
        actionId = actionId.trim();
        if (name == null || name.isBlank()) name = actionId;
        else name = name.trim();
        targetMode = targetMode == null ? ActionTargetMode.SELF : targetMode;
        legalTargetIds = legalTargetIds == null ? List.of() : List.copyOf(legalTargetIds);
    }
}
