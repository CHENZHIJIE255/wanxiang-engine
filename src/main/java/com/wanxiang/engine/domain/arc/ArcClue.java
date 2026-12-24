package com.wanxiang.engine.domain.arc;

import lombok.*;

/** 支线线索领域模型：只在节点解锁后才可见。 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ArcClue {

    private String id;
    private String arcId;
    private String nodeId;
    private String content;
    private boolean unlocked;
}
