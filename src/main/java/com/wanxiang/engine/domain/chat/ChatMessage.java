package com.wanxiang.engine.domain.chat;

import java.util.LinkedHashMap;
import java.util.Map;

/** 单条聊天消息；属于 ChatState 的 L1 原文记忆。 */
public record ChatMessage(int messageNo, ChatRole role, String speakerId, String speakerName, String text) {

    public ChatMessage {
        if (messageNo < 0) throw new IllegalArgumentException("messageNo cannot be negative");
        role = role == null ? ChatRole.SYSTEM : role;
        speakerId = speakerId == null ? "" : speakerId.trim();
        speakerName = speakerName == null ? "" : speakerName.trim();
        text = text == null ? "" : text;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("messageNo", messageNo);
        out.put("role", role.name());
        out.put("speakerId", speakerId);
        out.put("speakerName", speakerName);
        out.put("text", text);
        return out;
    }

    public static ChatMessage fromMap(Map<?, ?> map) {
        if (map == null) return null;
        return new ChatMessage(
                asInt(map.get("messageNo")),
                asRole(map.get("role")),
                asString(map.get("speakerId")),
                asString(map.get("speakerName")),
                asString(map.get("text"))
        );
    }

    private static ChatRole asRole(Object value) {
        if (value == null) return ChatRole.SYSTEM;
        try {
            return ChatRole.valueOf(String.valueOf(value).trim().toUpperCase(java.util.Locale.ROOT));
        } catch (Exception e) {
            return ChatRole.SYSTEM;
        }
    }

    private static String asString(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static int asInt(Object value) {
        if (value instanceof Number n) return n.intValue();
        if (value == null) return 0;
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
