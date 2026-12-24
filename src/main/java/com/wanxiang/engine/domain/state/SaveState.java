package com.wanxiang.engine.domain.state;

import lombok.*;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/** 存档状态领域聚合：世界时钟、位置、主角、队伍与动态状态 data，不依赖 JPA。 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SaveState {

    /** 存档槽名，如 slot1 */
    private String slot;

    private int day;
    private int hour;
    private int minute;

    private String locationId;
    private String playerId;
    private String chapter;

    /** 队伍、flags、章节进度等 */
    @Builder.Default
    private Map<String, Object> data = new HashMap<>();

    /** 乐观锁版本（领域层保留兼容字段，持久化由 JPA 适配器映射） */
    private Long version;

    @Builder.Default
    private Instant updatedAt = Instant.now();
}
