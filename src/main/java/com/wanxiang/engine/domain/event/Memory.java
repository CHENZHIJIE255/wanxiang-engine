package com.wanxiang.engine.domain.event;

import lombok.*;

/** 角色主观记忆领域模型：不依赖 JPA，持久化由 MemoryEntity + MemoryMapper 负责。 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Memory {

    private String id;
    private String actorId;
    private String eventId;
    private String note;
    private String emotion;
    private double salience;
    private int day;
    private int hour;
    private int minute;
    private boolean important;

    @Builder.Default
    private String subjectIds = "";

    @Builder.Default
    private String kind = "event";

    @Builder.Default
    private String keywords = "";

    private Integer turnNo;
}
