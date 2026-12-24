package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.ActorEntity;
import com.wanxiang.engine.domain.actor.Actor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Actor 领域模型与 actors JPA Entity 的映射器。 */
@Component
public class ActorMapper {

    public Actor toDomain(ActorEntity e) {
        if (e == null) return null;
        return Actor.builder()
                .id(e.getId())
                .kind(e.getKind())
                .name(e.getName())
                .control(e.getControl())
                .templates(e.getTemplates() == null ? new ArrayList<>() : new ArrayList<>(e.getTemplates()))
                .data(copyMap(e.getData()))
                .version(e.getVersion())
                .build();
    }

    public ActorEntity toEntity(Actor a) {
        if (a == null) return null;
        return ActorEntity.builder()
                .id(a.getId())
                .kind(a.getKind())
                .name(a.getName())
                .control(a.getControl())
                .templates(a.getTemplates() == null ? new ArrayList<>() : new ArrayList<>(a.getTemplates()))
                .data(copyMap(a.getData()))
                .version(a.getVersion())
                .build();
    }

    public void copyInto(Actor a, ActorEntity target) {
        target.setId(a.getId());
        target.setKind(a.getKind());
        target.setName(a.getName());
        target.setControl(a.getControl());
        target.setTemplates(a.getTemplates() == null ? new ArrayList<>() : new ArrayList<>(a.getTemplates()));
        target.setData(copyMap(a.getData()));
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
