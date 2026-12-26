package com.wanxiang.engine.domain.state;

/** 回合历史/当前选项的 typed 快照。 */
public record TurnOption(String kind, String text) {
    public TurnOption {
        kind = kind == null ? "" : kind.trim();
        text = text == null ? "" : text.trim();
    }
}
