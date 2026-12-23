package com.wanxiang.engine.service.character;

import java.util.List;

/** 角色记忆切片强类型：通用近期记忆、近期事件、以及某目标角色的专项记忆。 */
public record CharacterMemorySlice(List<String> memories, List<String> recentEvents,
                                   List<String> subjectMemories, String subjectName) {
    public CharacterMemorySlice(List<String> memories, List<String> recentEvents) {
        this(memories, recentEvents, List.of(), "");
    }

    public static final CharacterMemorySlice EMPTY = new CharacterMemorySlice(List.of(), List.of(), List.of(), "");
}
