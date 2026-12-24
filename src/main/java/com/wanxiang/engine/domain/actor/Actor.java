package com.wanxiang.engine.domain.actor;

import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import lombok.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 角色/派系/地区领域模型：不依赖 JPA，持久化由 ActorEntity + ActorMapper 负责。 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Actor {

    private String id;
    private ActorKind kind;
    private String name;
    private Control control;

    @Builder.Default
    private List<String> templates = new ArrayList<>();

    @Builder.Default
    private Map<String, Object> data = new HashMap<>();

    private Long version;
}
