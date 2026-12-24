package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.SaveStateEntity;
import com.wanxiang.engine.domain.state.SaveState;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** SaveState 领域聚合与 save_states JPA Entity 的映射器。 */
@Component
public class SaveStateMapper {

    public SaveState toDomain(SaveStateEntity e) {
        if (e == null) return null;
        return SaveState.builder()
                .slot(e.getSlot())
                .day(e.getDay())
                .hour(e.getHour())
                .minute(e.getMinute())
                .locationId(e.getLocationId())
                .playerId(e.getPlayerId())
                .chapter(e.getChapter())
                .data(copyMap(e.getData()))
                .version(e.getVersion())
                .updatedAt(e.getUpdatedAt())
                .build();
    }

    public SaveStateEntity toEntity(SaveState s) {
        if (s == null) return null;
        return SaveStateEntity.builder()
                .slot(s.getSlot())
                .day(s.getDay())
                .hour(s.getHour())
                .minute(s.getMinute())
                .locationId(s.getLocationId())
                .playerId(s.getPlayerId())
                .chapter(s.getChapter())
                .data(copyMap(s.getData()))
                .version(s.getVersion())
                .updatedAt(s.getUpdatedAt())
                .build();
    }

    /** 将领域字段复制到已存在的持久化实体（version 由 JPA 管理，不覆盖）。 */
    public void copyInto(SaveState s, SaveStateEntity target) {
        target.setSlot(s.getSlot());
        target.setDay(s.getDay());
        target.setHour(s.getHour());
        target.setMinute(s.getMinute());
        target.setLocationId(s.getLocationId());
        target.setPlayerId(s.getPlayerId());
        target.setChapter(s.getChapter());
        target.setData(copyMap(s.getData()));
        target.setUpdatedAt(s.getUpdatedAt());
    }

    private static Map<String, Object> copyMap(Map<?, ?> source) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (source == null) return out;
        for (Map.Entry<?, ?> e : source.entrySet()) out.put(String.valueOf(e.getKey()), copyValue(e.getValue()));
        return out;
    }

    private static Object copyValue(Object value) {
        if (value instanceof Map<?, ?> m) return copyMap(m);
        if (value instanceof List<?> l) {
            List<Object> out = new ArrayList<>(l.size());
            for (Object o : l) out.add(copyValue(o));
            return out;
        }
        return value;
    }
}
