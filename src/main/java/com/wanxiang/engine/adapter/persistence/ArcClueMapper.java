package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.ArcClueEntity;
import com.wanxiang.engine.domain.arc.ArcClue;
import org.springframework.stereotype.Component;

/** ArcClue 领域模型与 arc_clues JPA 实体映射器。 */
@Component
public class ArcClueMapper {

    public ArcClue toDomain(ArcClueEntity e) {
        if (e == null) return null;
        return ArcClue.builder()
                .id(e.getId()).arcId(e.getArcId()).nodeId(e.getNodeId())
                .content(e.getContent()).unlocked(e.isUnlocked())
                .build();
    }

    public ArcClueEntity toEntity(ArcClue c) {
        if (c == null) return null;
        return ArcClueEntity.builder()
                .id(c.getId()).arcId(c.getArcId()).nodeId(c.getNodeId())
                .content(c.getContent()).unlocked(c.isUnlocked())
                .build();
    }
}
