package com.wanxiang.engine.domain.arc;

import lombok.*;

import java.util.HashMap;
import java.util.Map;

/** 支线节点领域模型：按 ord 顺序推进。 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ArcNode {

    private String id;
    private String arcId;
    private int ord;

    @Builder.Default
    private Map<String, Object> trigger = new HashMap<>();

    private String scene;
    private String raw;
}
