package com.wanxiang.engine.adapter.persistence.entity;

import jakarta.persistence.*;
import lombok.*;

/** world_facts 表的 JPA 实体；领域模型为 domain.content.WorldFact。 */
@Entity
@Table(name = "world_facts")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorldFactEntity {

    @Id
    @Column(length = 16)
    private String id;

    @Column(nullable = false, length = 1024)
    private String text;

    @Column(length = 16)
    private String lockedUntil;

    @Column(length = 512)
    private String keywords;
}
