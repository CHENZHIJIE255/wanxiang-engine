package com.wanxiang.engine.service.turn;

import com.wanxiang.engine.domain.state.GameMode;

/**
 * 共享提交信封：携带外层模式/epoch/活动循环/回合栅栏与循环准备好的强类型草稿。
 * 提交入口只接受本对象；旧 Story applier 内部的兼容转换留在落库适配层。
 */
public record TurnCommit(GameMode mode, long expectedModeEpoch, String activeLoopId,
                         int expectedTurnNo, String input, TurnDraft draft) {

    public TurnCommit {
        if (mode == null) throw new IllegalArgumentException("Game mode is required");
        if (draft == null) throw new IllegalArgumentException("Turn draft is required");
        input = input == null ? "" : input;
        if (activeLoopId != null) {
            String trimmed = activeLoopId.trim();
            activeLoopId = trimmed.isEmpty() ? null : trimmed;
        }
    }
}
