package com.wanxiang.engine.domain.event;

import com.wanxiang.engine.domain.shared.EventRole;
import lombok.*;

/** 事件参与者领域模型：不依赖 JPA，持久化由 EventActorEntity + EventActorMapper 负责。 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventActor {

    private String eventId;
    private String actorId;
    private EventRole role;
}
