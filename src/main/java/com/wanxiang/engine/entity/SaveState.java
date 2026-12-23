package com.wanxiang.engine.entity;

import com.wanxiang.engine.convert.JsonMapConverter;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/** 存档主状态：世界时钟、位置、主角、队伍等 */
@Entity
@Table(name = "save_states")
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class SaveState {

    /** 存档槽名，如 slot1 */
    @Id
    @Column(length = 16)
    private String slot;

    private int day;
    private int hour;
    private int minute;

    @Column(length = 16)
    private String locationId;

    @Column(length = 16)
    private String playerId;

    @Column(length = 32)
    private String chapter;

    /** 队伍、flags、章节进度等 */
    @Convert(converter = JsonMapConverter.class)
    @Column(columnDefinition = "CLOB")
    @Builder.Default
    private Map<String, Object> data = new HashMap<>();

    @Version
    private Long version;

    @Builder.Default
    private Instant updatedAt = Instant.now();
}
