package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.TemplateEntity;
import com.wanxiang.engine.domain.content.Template;
import org.springframework.stereotype.Component;

/** Template 领域模型与 templates JPA 实体映射器。 */
@Component
public class TemplateMapper {

    public Template toDomain(TemplateEntity e) {
        if (e == null) return null;
        return Template.builder().id(e.getId()).name(e.getName()).data(MapCopySupport.copyMap(e.getData())).build();
    }

    public TemplateEntity toEntity(Template t) {
        if (t == null) return null;
        return TemplateEntity.builder().id(t.getId()).name(t.getName()).data(MapCopySupport.copyMap(t.getData())).build();
    }
}
