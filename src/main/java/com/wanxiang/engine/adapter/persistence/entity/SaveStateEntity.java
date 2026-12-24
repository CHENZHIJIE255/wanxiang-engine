package com.wanxiang.engine.adapter.persistence.entity;

import com.wanxiang.engine.adapter.persistence.JsonMapConverter;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/** save_states 表的 JPA 实体；领域模型为 domain.state.SaveState。 */
@Entity
@Table(name = "save_states")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SaveStateEntity {

    @Id
    @Column(length = 16)
    private String slot;

    private int day;
    private int hour;
    private int minute;

    @Column(length = 16)
    private String locationId;

    @Column(length = 16)
    private String playerId;

    @Column(length = 32)
    private String chapter;

    @Convert(converter = JsonMapConverter.class)
    @Column(columnDefinition = "CLOB")
    @Builder.Default
    private Map<String, Object> data = new HashMap<>();

    @Version
    private Long version;

    @Builder.Default
    private Instant updatedAt = Instant.now();
}
