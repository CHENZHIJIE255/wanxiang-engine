package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.ThreadItemEntity;
import com.wanxiang.engine.domain.thread.ThreadItem;
import org.springframework.stereotype.Component;

/** ThreadItem 领域模型与 threads JPA 实体映射器。 */
@Component
public class ThreadItemMapper {

    public ThreadItem toDomain(ThreadItemEntity e) {
        if (e == null) return null;
        return ThreadItem.builder().id(e.getId()).text(e.getText()).expires(e.getExpires()).status(e.getStatus()).build();
    }

    public ThreadItemEntity toEntity(ThreadItem t) {
        if (t == null) return null;
        return ThreadItemEntity.builder().id(t.getId()).text(t.getText()).expires(t.getExpires()).status(t.getStatus()).build();
    }
}
