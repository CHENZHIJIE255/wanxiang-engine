package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.ArcNodeEntity;
import com.wanxiang.engine.domain.arc.ArcNode;
import org.springframework.stereotype.Component;

/** ArcNode 领域模型与 arc_nodes JPA 实体映射器。 */
@Component
public class ArcNodeMapper {

    public ArcNode toDomain(ArcNodeEntity e) {
        if (e == null) return null;
        return ArcNode.builder()
                .id(e.getId()).arcId(e.getArcId()).ord(e.getOrd())
                .trigger(MapCopySupport.copyMap(e.getTrigger())).scene(e.getScene()).raw(e.getRaw())
                .build();
    }

    public ArcNodeEntity toEntity(ArcNode n) {
        if (n == null) return null;
        return ArcNodeEntity.builder()
                .id(n.getId()).arcId(n.getArcId()).ord(n.getOrd())
                .trigger(MapCopySupport.copyMap(n.getTrigger())).scene(n.getScene()).raw(n.getRaw())
                .build();
    }
}
