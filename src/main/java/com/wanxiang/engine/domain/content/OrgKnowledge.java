package com.wanxiang.engine.domain.content;

import lombok.*;

/** 组织层面的知识条目领域模型，带最低密级。 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrgKnowledge {

    private String id;
    private String orgId;
    private String factId;
    private int minClearance;
    private String source;
    private double confidence;
}
