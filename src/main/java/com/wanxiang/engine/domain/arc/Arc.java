package com.wanxiang.engine.domain.arc;

import com.wanxiang.engine.domain.shared.ArcKind;
import lombok.*;

import java.util.HashMap;
import java.util.Map;

/** 支线 / 主线包领域模型：纯 Java 对象，持久化由 ArcEntity + ArcMapper 负责。 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Arc {

    private String id;
    private ArcKind kind;
    private String title;
    private String cause;
    private String truth;
    private int windowFromHour;
    private int windowToHour;
    private String status;

    @Builder.Default
    private Map<String, Object> data = new HashMap<>();
}
