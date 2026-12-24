package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.ArcEntity;
import com.wanxiang.engine.domain.arc.Arc;
import org.springframework.stereotype.Component;

/** Arc 领域模型与 arcs JPA 实体映射器。 */
@Component
public class ArcMapper {

    public Arc toDomain(ArcEntity e) {
        if (e == null) return null;
        return Arc.builder()
                .id(e.getId()).kind(e.getKind()).title(e.getTitle()).cause(e.getCause()).truth(e.getTruth())
                .windowFromHour(e.getWindowFromHour()).windowToHour(e.getWindowToHour())
                .status(e.getStatus()).data(MapCopySupport.copyMap(e.getData()))
                .build();
    }

    public ArcEntity toEntity(Arc a) {
        if (a == null) return null;
        return ArcEntity.builder()
                .id(a.getId()).kind(a.getKind()).title(a.getTitle()).cause(a.getCause()).truth(a.getTruth())
                .windowFromHour(a.getWindowFromHour()).windowToHour(a.getWindowToHour())
                .status(a.getStatus()).data(MapCopySupport.copyMap(a.getData()))
                .build();
    }
}
