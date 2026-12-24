package com.wanxiang.engine.adapter.persistence.entity;

import com.wanxiang.engine.adapter.persistence.JsonMapConverter;
import jakarta.persistence.*;
import lombok.*;

import java.util.HashMap;
import java.util.Map;

/** arc_nodes 表的 JPA 实体；领域模型为 domain.arc.ArcNode。 */
@Entity
@Table(name = "arc_nodes", indexes = @Index(name = "idx_node_arc", columnList = "arcId"))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ArcNodeEntity {

    @Id
    @Column(length = 16)
    private String id;

    @Column(nullable = false, length = 16)
    private String arcId;

    private int ord;

    @Convert(converter = JsonMapConverter.class)
    @Column(columnDefinition = "CLOB")
    @Builder.Default
    private Map<String, Object> trigger = new HashMap<>();

    @Column(columnDefinition = "CLOB")
    private String scene;

    @Column(columnDefinition = "CLOB")
    private String raw;
}
