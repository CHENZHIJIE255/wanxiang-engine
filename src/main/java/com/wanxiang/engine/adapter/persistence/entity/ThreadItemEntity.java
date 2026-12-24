package com.wanxiang.engine.adapter.persistence.entity;

import jakarta.persistence.*;
import lombok.*;

/** threads 表的 JPA 实体；领域模型为 domain.thread.ThreadItem。 */
@Entity
@Table(name = "threads")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ThreadItemEntity {

    @Id
    @Column(length = 16)
    private String id;

    @Column(length = 256)
    private String text;

    @Column(length = 32)
    private String expires;

    @Column(length = 12)
    private String status;
}
