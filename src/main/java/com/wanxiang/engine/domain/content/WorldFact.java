package com.wanxiang.engine.domain.content;

import lombok.*;

/** 世界真相表领域模型：客观事实，可带解锁节点。 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorldFact {

    private String id;
    private String text;
    private String lockedUntil;
    private String keywords;
}
