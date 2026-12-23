package com.wanxiang.engine.entity;

import jakarta.persistence.*;
import lombok.*;

/** 态度条目：观察者对对象的一条评价 */
@Entity
@Table(name = "attitudes", indexes = @Index(name = "idx_att_pair", columnList = "observerId,targetId"))
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class Attitude {

    @Id
    @Column(length = 16)
    private String id;

    @Column(nullable = false, length = 16)
    private String observerId;

    @Column(nullable = false, length = 16)
    private String targetId;

    /** 具体事件：他做了什么 */
    @Column(length = 256)
    private String deed;

    private double sentiment;

    /** 0~1 信息可信度（亲历 1，传闻 0.4） */
    private double confidence;

    @Column(length = 128)
    private String source;

    @Column(length = 16)
    private String eventId;

    private int day;
}
