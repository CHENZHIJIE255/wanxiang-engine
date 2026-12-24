package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.AttitudeEntity;
import com.wanxiang.engine.domain.actor.Attitude;
import org.springframework.stereotype.Component;

/** Attitude 领域模型与 attitudes JPA 实体映射器。 */
@Component
public class AttitudeMapper {

    public Attitude toDomain(AttitudeEntity e) {
        if (e == null) return null;
        return Attitude.builder()
                .id(e.getId()).observerId(e.getObserverId()).targetId(e.getTargetId()).deed(e.getDeed())
                .sentiment(e.getSentiment()).confidence(e.getConfidence()).source(e.getSource())
                .eventId(e.getEventId()).day(e.getDay())
                .build();
    }

    public AttitudeEntity toEntity(Attitude a) {
        if (a == null) return null;
        return AttitudeEntity.builder()
                .id(a.getId()).observerId(a.getObserverId()).targetId(a.getTargetId()).deed(a.getDeed())
                .sentiment(a.getSentiment()).confidence(a.getConfidence()).source(a.getSource())
                .eventId(a.getEventId()).day(a.getDay())
                .build();
    }
}
