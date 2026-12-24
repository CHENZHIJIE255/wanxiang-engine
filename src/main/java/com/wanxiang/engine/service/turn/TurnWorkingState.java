package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.state.SaveStateData;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 回合 prepare 阶段的显式工作状态：
 * - 从数据库读出的原始 SaveState 只作为只读基线保存，prepare 期间的事实清理/秘密暴露合并等
 *   只作用于本工作副本，不会隐式修改基线实体；
 * - prepare 各阶段只产出 TurnDraft；apply 阶段在事务中重新加载规范 SaveState 并统一落库。
 */
final class TurnWorkingState {

    private final SaveState state;
    private final SaveStateData data;

    private TurnWorkingState(SaveState state) {
        this.state = state;
        this.data = SaveStateData.of(state);
    }

    static TurnWorkingState promptCopyOf(SaveState snapshot, ObjectMapper om) {
        if (snapshot == null) throw new IllegalArgumentException("SaveState snapshot is required");
        SaveState copy = SaveState.builder()
                .slot(snapshot.getSlot())
                .day(snapshot.getDay())
                .hour(snapshot.getHour())
                .minute(snapshot.getMinute())
                .locationId(snapshot.getLocationId())
                .playerId(snapshot.getPlayerId())
                .chapter(snapshot.getChapter())
                .data(deepCopyData(snapshot.getData(), om))
                .updatedAt(snapshot.getUpdatedAt())
                .build();
        return new TurnWorkingState(copy);
    }

    SaveState state() {
        return state;
    }

    SaveStateData data() {
        return data;
    }

    private static Map<String, Object> deepCopyData(Map<String, Object> data, ObjectMapper om) {
        if (data == null) return new LinkedHashMap<>();
        try {
            byte[] json = om.writeValueAsBytes(data);
            Map<String, Object> copy = om.readValue(json, new TypeReference<LinkedHashMap<String, Object>>() {});
            return copy == null ? new LinkedHashMap<>() : copy;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to copy SaveState working data: " + e.getMessage(), e);
        }
    }
}
