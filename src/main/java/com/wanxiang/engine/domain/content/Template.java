package com.wanxiang.engine.domain.content;

import lombok.*;

import java.util.HashMap;
import java.util.Map;

/** 模板基类领域模型：commonKnowledge / worldview / values / constraints / needs。 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Template {

    private String id;
    private String name;

    @Builder.Default
    private Map<String, Object> data = new HashMap<>();
}
