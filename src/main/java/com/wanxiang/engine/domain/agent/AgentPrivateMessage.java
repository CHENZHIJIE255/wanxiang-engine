package com.wanxiang.engine.domain.agent;

/** 角色 Agent 的私聊草案；to 为解析态目标，targetId/targetName 为闸门校验后的规范目标。 */
public record AgentPrivateMessage(
        String to,
        String targetId,
        String targetName,
        String text,
        String purpose,
        Boolean expectsReply) {
    public AgentPrivateMessage {
        to = blankToNull(to);
        targetId = blankToNull(targetId);
        targetName = blankToNull(targetName);
        text = blankToNull(text);
        purpose = blankToNull(purpose);
    }

    public AgentPrivateMessage(String to, String text, String purpose, Boolean expectsReply) {
        this(to, null, null, text, purpose, expectsReply);
    }

    private static String blankToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
