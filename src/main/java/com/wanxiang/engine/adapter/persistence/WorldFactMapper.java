package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.WorldFactEntity;
import com.wanxiang.engine.domain.content.WorldFact;
import org.springframework.stereotype.Component;

/** WorldFact 领域模型与 world_facts JPA 实体映射器。 */
@Component
public class WorldFactMapper {

    public WorldFact toDomain(WorldFactEntity e) {
        if (e == null) return null;
        return WorldFact.builder().id(e.getId()).text(e.getText()).lockedUntil(e.getLockedUntil()).keywords(e.getKeywords()).build();
    }

    public WorldFactEntity toEntity(WorldFact f) {
        if (f == null) return null;
        return WorldFactEntity.builder().id(f.getId()).text(f.getText()).lockedUntil(f.getLockedUntil()).keywords(f.getKeywords()).build();
    }
}
