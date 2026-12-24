package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.MemoryEntity;
import com.wanxiang.engine.domain.event.Memory;
import org.springframework.stereotype.Component;

/** Memory 领域模型与 JPA MemoryEntity 的映射器。 */
@Component
public class MemoryMapper {

    public Memory toDomain(MemoryEntity e) {
        if (e == null) return null;
        return Memory.builder()
                .id(e.getId()).actorId(e.getActorId()).eventId(e.getEventId())
                .note(e.getNote()).emotion(e.getEmotion()).salience(e.getSalience())
                .day(e.getDay()).hour(e.getHour()).minute(e.getMinute()).important(e.isImportant())
                .subjectIds(e.getSubjectIds()).kind(e.getKind()).keywords(e.getKeywords()).turnNo(e.getTurnNo())
                .build();
    }

    public MemoryEntity toEntity(Memory m) {
        if (m == null) return null;
        return MemoryEntity.builder()
                .id(m.getId()).actorId(m.getActorId()).eventId(m.getEventId())
                .note(m.getNote()).emotion(m.getEmotion()).salience(m.getSalience())
                .day(m.getDay()).hour(m.getHour()).minute(m.getMinute()).important(m.isImportant())
                .subjectIds(m.getSubjectIds()).kind(m.getKind()).keywords(m.getKeywords()).turnNo(m.getTurnNo())
                .build();
    }
}
