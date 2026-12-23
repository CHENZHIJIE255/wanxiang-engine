package com.wanxiang.engine.entity;

import jakarta.persistence.*;
import lombok.*;

/** 事件日志：只追加，不改写 */
@Entity
@Table(name = "events", indexes = {
        @Index(name = "idx_event_time", columnList = "day,hour,minute"),
        @Index(name = "idx_event_region", columnList = "regionId")
})
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class Event {

    @Id
    @Column(length = 16)
    private String id;

    private int day;
    private int hour;
    private int minute;

    /** 发生地区（actor id） */
    @Column(length = 16)
    private String regionId;

    /** 具体地点（actor id 或地点 id） */
    @Column(length = 16)
    private String placeId;

    @Column(nullable = false, length = 1024)
    private String summary;

    /** 0~1 重要度，参与记忆检索打分 */
    private double importance;

    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private Scope scope;

    /** 出自第几回合 */
    private Integer turnNo;

    /** 附加细节（JSON） */
    @Column(columnDefinition = "CLOB")
    private String raw;
}
