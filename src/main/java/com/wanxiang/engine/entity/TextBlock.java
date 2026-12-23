package com.wanxiang.engine.entity;

import jakarta.persistence.*;
import lombok.*;

/** 长文本：人物散文、例子、支线起因/真相/场景；Markdown */
@Entity
@Table(name = "text_blocks", indexes = @Index(name = "idx_tb_owner", columnList = "ownerType,ownerId"))
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class TextBlock {

    @Id
    @Column(length = 16)
    private String id;

    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private OwnerType ownerType;

    @Column(length = 16)
    private String ownerId;

    /** persona / examples / secrets / cause / truth / scene */
    @Column(nullable = false, length = 32)
    private String field;

    @Lob
    @Column(nullable = false)
    private String content;

    /** 只给 GM 看（如 secrets） */
    private boolean gmOnly;
}
