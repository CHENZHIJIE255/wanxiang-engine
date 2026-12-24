package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.TextBlockEntity;
import com.wanxiang.engine.domain.content.TextBlock;
import org.springframework.stereotype.Component;

/** TextBlock 领域模型与 text_blocks JPA 实体映射器。 */
@Component
public class TextBlockMapper {

    public TextBlock toDomain(TextBlockEntity e) {
        if (e == null) return null;
        return TextBlock.builder().id(e.getId()).ownerType(e.getOwnerType()).ownerId(e.getOwnerId())
                .field(e.getField()).content(e.getContent()).gmOnly(e.isGmOnly()).build();
    }

    public TextBlockEntity toEntity(TextBlock t) {
        if (t == null) return null;
        return TextBlockEntity.builder().id(t.getId()).ownerType(t.getOwnerType()).ownerId(t.getOwnerId())
                .field(t.getField()).content(t.getContent()).gmOnly(t.isGmOnly()).build();
    }
}
