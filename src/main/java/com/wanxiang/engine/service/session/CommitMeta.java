package com.wanxiang.engine.service.session;

import com.wanxiang.engine.domain.state.GameMode;

/** 统一提交栅栏：外层模式/epoch/活动循环/故事回合与循环内部 revision。 */
public record CommitMeta(
        GameMode mode,
        long expectedModeEpoch,
        String activeLoopId,
        int expectedTurnNo,
        long expectedRevision
) {
    public CommitMeta {
        if (mode == null) throw new IllegalArgumentException("Game mode is required");
        if (expectedModeEpoch < 0) throw new IllegalArgumentException("expectedModeEpoch cannot be negative");
        if (expectedRevision < 0) throw new IllegalArgumentException("expectedRevision cannot be negative");
        if (activeLoopId != null) {
            String trimmed = activeLoopId.trim();
            activeLoopId = trimmed.isEmpty() ? null : trimmed;
        }
    }
}
