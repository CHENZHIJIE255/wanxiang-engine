package com.wanxiang.engine.domain.state;

/**
 * 三循环会话状态：同一时间只允许一个活动循环。
 * 模式转换集中在这里校验；modeEpoch 在每次转换时递增，用于拒绝旧模式的过期提交。
 */
public record GameSessionState(GameMode mode, String activeEncounterId, String activeChatId, long modeEpoch) {

    public GameSessionState {
        mode = mode == null ? GameMode.STORY : mode;
        activeEncounterId = blankToNull(activeEncounterId);
        activeChatId = blankToNull(activeChatId);
        if (modeEpoch < 0) throw new IllegalArgumentException("modeEpoch cannot be negative");
        switch (mode) {
            case STORY -> {
                if (activeEncounterId != null || activeChatId != null) {
                    throw new IllegalArgumentException("STORY mode cannot have an active encounter or chat");
                }
            }
            case COMBAT -> {
                if (activeEncounterId == null) throw new IllegalArgumentException("COMBAT mode requires activeEncounterId");
                if (activeChatId != null) throw new IllegalArgumentException("COMBAT mode cannot have activeChatId");
            }
            case CHAT -> {
                if (activeChatId == null) throw new IllegalArgumentException("CHAT mode requires activeChatId");
                if (activeEncounterId != null) throw new IllegalArgumentException("CHAT mode cannot have activeEncounterId");
            }
        }
    }

    public static GameSessionState story() {
        return new GameSessionState(GameMode.STORY, null, null, 0);
    }

    public GameSessionState enterCombat(String encounterId) {
        if (mode != GameMode.STORY) {
            throw new IllegalStateException("Cannot enter COMBAT from " + mode);
        }
        if (blankToNull(encounterId) == null) throw new IllegalArgumentException("encounterId is required");
        return new GameSessionState(GameMode.COMBAT, encounterId, null, modeEpoch + 1);
    }

    public GameSessionState finishCombat() {
        if (mode != GameMode.COMBAT) throw new IllegalStateException("Not in COMBAT mode");
        return storyAt(modeEpoch + 1);
    }

    public GameSessionState enterChat(String chatId) {
        if (mode != GameMode.STORY) {
            throw new IllegalStateException("Cannot enter CHAT from " + mode);
        }
        if (blankToNull(chatId) == null) throw new IllegalArgumentException("chatId is required");
        return new GameSessionState(GameMode.CHAT, null, chatId, modeEpoch + 1);
    }

    public GameSessionState finishChat() {
        if (mode != GameMode.CHAT) throw new IllegalStateException("Not in CHAT mode");
        return storyAt(modeEpoch + 1);
    }

    public String activeLoopId() {
        return switch (mode) {
            case COMBAT -> activeEncounterId;
            case CHAT -> activeChatId;
            case STORY -> null;
        };
    }

    private static GameSessionState storyAt(long epoch) {
        return new GameSessionState(GameMode.STORY, null, null, epoch);
    }

    private static String blankToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
