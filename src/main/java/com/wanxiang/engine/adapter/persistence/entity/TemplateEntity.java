package com.wanxiang.engine.adapter.persistence.entity;

import com.wanxiang.engine.adapter.persistence.JsonMapConverter;
import jakarta.persistence.*;
import lombok.*;

import java.util.HashMap;
import java.util.Map;

/** templates 表的 JPA 实体；领域模型为 domain.content.Template。 */
@Entity
@Table(name = "templates")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TemplateEntity {

    @Id
    @Column(length = 16)
    private String id;

    @Column(nullable = false, length = 64)
    private String name;

    @Convert(converter = JsonMapConverter.class)
    @Column(columnDefinition = "CLOB")
    @Builder.Default
    private Map<String, Object> data = new HashMap<>();
}
