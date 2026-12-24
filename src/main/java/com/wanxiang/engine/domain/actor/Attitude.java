package com.wanxiang.engine.domain.actor;

import lombok.*;

/** 态度条目领域模型：观察者对对象的一条评价。 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Attitude {

    private String id;
    private String observerId;
    private String targetId;
    private String deed;
    private double sentiment;
    private double confidence;
    private String source;
    private String eventId;
    private int day;
}
