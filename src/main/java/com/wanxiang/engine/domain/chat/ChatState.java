package com.wanxiang.engine.domain.chat;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 单角色聊天会话状态；内部消息计数与 L1 临时记忆独立于外层 turnNo。 */
public record ChatState(
        String chatId,
        String partnerActorId,
        String partnerName,
        int startedTurn,
        int messageNo,
        List<ChatMessage> messages,
        String rollingSummary,
        List<String> pinnedFacts,
        long revision
) {
    public ChatState {
        chatId = chatId == null ? "" : chatId.trim();
        if (chatId.isBlank()) throw new IllegalArgumentException("chatId is required");
        partnerActorId = partnerActorId == null ? "" : partnerActorId.trim();
        partnerName = partnerName == null ? "" : partnerName.trim();
        if (startedTurn < 0) throw new IllegalArgumentException("startedTurn cannot be negative");
        if (messageNo < 0) throw new IllegalArgumentException("messageNo cannot be negative");
        if (revision < 0) throw new IllegalArgumentException("revision cannot be negative");
        messages = messages == null ? List.of() : List.copyOf(messages);
        rollingSummary = rollingSummary == null ? "" : rollingSummary;
        pinnedFacts = copyStrings(pinnedFacts);
    }

    public ChatState withRevision(long nextRevision) {
        if (nextRevision < 0) throw new IllegalArgumentException("revision cannot be negative");
        return new ChatState(chatId, partnerActorId, partnerName, startedTurn, messageNo,
                messages, rollingSummary, pinnedFacts, nextRevision);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("chatId", chatId);
        out.put("partnerActorId", partnerActorId);
        out.put("partnerName", partnerName);
        out.put("startedTurn", startedTurn);
        out.put("messageNo", messageNo);
        List<Map<String, Object>> msgs = new ArrayList<>();
        for (ChatMessage message : messages) if (message != null) msgs.add(message.toMap());
        out.put("messages", msgs);
        out.put("rollingSummary", rollingSummary);
        out.put("pinnedFacts", new ArrayList<>(pinnedFacts));
        out.put("revision", revision);
        return out;
    }

    public static ChatState fromMap(Map<?, ?> map) {
        if (map == null) return null;
        List<ChatMessage> messages = new ArrayList<>();
        if (map.get("messages") instanceof Collection<?> rawMessages) {
            for (Object item : rawMessages) {
                if (item instanceof Map<?, ?> m) {
                    ChatMessage message = ChatMessage.fromMap(m);
                    if (message != null) messages.add(message);
                }
            }
        }
        return new ChatState(
                asString(map.get("chatId")),
                asString(map.get("partnerActorId")),
                asString(map.get("partnerName")),
                asInt(map.get("startedTurn")),
                asInt(map.get("messageNo")),
                messages,
                asString(map.get("rollingSummary")),
                asStringList(map.get("pinnedFacts")),
                asLong(map.get("revision"))
        );
    }

    private static List<String> copyStrings(List<String> values) {
        if (values == null || values.isEmpty()) return List.of();
        List<String> out = new ArrayList<>();
        for (String value : values) if (value != null) out.add(value);
        return List.copyOf(out);
    }

    private static List<String> asStringList(Object raw) {
        if (!(raw instanceof Collection<?> c)) return List.of();
        List<String> out = new ArrayList<>();
        for (Object value : c) if (value != null) out.add(String.valueOf(value));
        return List.copyOf(out);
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

    private static long asLong(Object value) {
        if (value instanceof Number n) return n.longValue();
        if (value == null) return 0L;
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}
