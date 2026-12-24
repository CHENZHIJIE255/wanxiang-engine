package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.BeliefEntity;
import com.wanxiang.engine.domain.actor.Belief;
import org.springframework.stereotype.Component;

/** Belief 领域模型与 beliefs JPA 实体映射器。 */
@Component
public class BeliefMapper {

    public Belief toDomain(BeliefEntity e) {
        if (e == null) return null;
        return Belief.builder()
                .id(e.getId()).holderId(e.getHolderId()).text(e.getText()).layer(e.getLayer())
                .certainty(e.getCertainty()).truthValue(e.getTruthValue()).source(e.getSource())
                .falsifiable(e.isFalsifiable()).factId(e.getFactId())
                .build();
    }

    public BeliefEntity toEntity(Belief b) {
        if (b == null) return null;
        return BeliefEntity.builder()
                .id(b.getId()).holderId(b.getHolderId()).text(b.getText()).layer(b.getLayer())
                .certainty(b.getCertainty()).truthValue(b.getTruthValue()).source(b.getSource())
                .falsifiable(b.isFalsifiable()).factId(b.getFactId())
                .build();
    }
}
