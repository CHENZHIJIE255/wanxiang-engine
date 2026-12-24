package com.wanxiang.engine.domain.event;

import com.wanxiang.engine.domain.shared.Scope;
import lombok.*;

/** 事件日志领域模型：不依赖 JPA，持久化由 EventEntity + EventMapper 负责。 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Event {

    private String id;
    private int day;
    private int hour;
    private int minute;
    private String regionId;
    private String placeId;
    private String summary;
    private double importance;
    private Scope scope;
    private Integer turnNo;
    private String raw;
}
