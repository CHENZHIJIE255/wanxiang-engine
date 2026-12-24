package com.wanxiang.engine.adapter.persistence.entity;

import com.wanxiang.engine.domain.shared.OwnerType;
import jakarta.persistence.*;
import lombok.*;

/** text_blocks 表的 JPA 实体；领域模型为 domain.content.TextBlock。 */
@Entity
@Table(name = "text_blocks", indexes = @Index(name = "idx_tb_owner", columnList = "ownerType,ownerId"))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TextBlockEntity {

    @Id
    @Column(length = 16)
    private String id;

    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private OwnerType ownerType;

    @Column(length = 16)
    private String ownerId;

    @Column(nullable = false, length = 32)
    private String field;

    @Lob
    @Column(nullable = false)
    private String content;

    private boolean gmOnly;
}
