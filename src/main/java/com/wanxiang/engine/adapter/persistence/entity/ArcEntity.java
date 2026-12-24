package com.wanxiang.engine.adapter.persistence.entity;

import com.wanxiang.engine.adapter.persistence.JsonMapConverter;
import com.wanxiang.engine.domain.shared.ArcKind;
import jakarta.persistence.*;
import lombok.*;

import java.util.HashMap;
import java.util.Map;

/** arcs 表的 JPA 实体；领域模型为 domain.arc.Arc。 */
@Entity
@Table(name = "arcs")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ArcEntity {

    @Id
    @Column(length = 16)
    private String id;

    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private ArcKind kind;

    @Column(nullable = false, length = 128)
    private String title;

    @Column(nullable = false, columnDefinition = "CLOB")
    private String cause;

    @Column(nullable = false, columnDefinition = "CLOB")
    private String truth;

    private int windowFromHour;
    private int windowToHour;

    @Column(length = 12)
    private String status;

    @Convert(converter = JsonMapConverter.class)
    @Column(columnDefinition = "CLOB")
    @Builder.Default
    private Map<String, Object> data = new HashMap<>();
}
