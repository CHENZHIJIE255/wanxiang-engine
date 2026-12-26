package com.wanxiang.engine.domain.state;

import java.util.List;

/** 页面可恢复的最近回合历史条目（typed；持久化由 SaveStateData codec 负责）。 */
public record RecentTurn(
        int turnNo,
        int day,
        int hour,
        int minute,
        String input,
        String narration,
        List<TurnOption> options,
        String ending
) {
    public RecentTurn {
        if (turnNo < 0) throw new IllegalArgumentException("turnNo cannot be negative");
        input = input == null ? "" : input;
        narration = narration == null ? "" : narration;
        options = options == null ? List.of() : List.copyOf(options);
        ending = ending == null || ending.isBlank() ? null : ending.trim();
    }

    public RecentTurn(int turnNo, int day, int hour, int minute, String input,
                      String narration, String ending) {
        this(turnNo, day, hour, minute, input, narration, List.of(), ending);
    }
}
