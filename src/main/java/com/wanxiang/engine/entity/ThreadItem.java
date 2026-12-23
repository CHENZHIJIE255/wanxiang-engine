package com.wanxiang.engine.entity;

import jakarta.persistence.*;
import lombok.*;

/** 未决线索 / 欠账 / 承诺 */
@Entity
@Table(name = "threads")
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class ThreadItem {

    @Id
    @Column(length = 16)
    private String id;

    @Column(length = 256)
    private String text;

    @Column(length = 32)
    private String expires;

    /** open / done / failed */
    @Column(length = 12)
    private String status;
}
