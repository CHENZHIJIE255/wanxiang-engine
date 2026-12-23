package com.wanxiang.engine.entity;

import com.wanxiang.engine.convert.JsonMapConverter;
import jakarta.persistence.*;
import lombok.*;

import java.util.HashMap;
import java.util.Map;

/** 支线 / 主线包：一次生成、冻结、只读运行 */
@Entity
@Table(name = "arcs")
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class Arc {

    @Id
    @Column(length = 16)
    private String id;

    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private ArcKind kind;

    @Column(nullable = false, length = 128)
    private String title;

    /** 起因（非空，来自 cause.md，长度不设硬上限） */
    @Column(nullable = false, columnDefinition = "CLOB")
    private String cause;

    /** 真相（非空，来自 truth.md，长度不设硬上限） */
    @Column(nullable = false, columnDefinition = "CLOB")
    private String truth;

    private int windowFromHour;
    private int windowToHour;

    /** DRAFT / FROZEN / ACTIVE / DONE */
    @Column(length = 12)
    private String status;

    /** 结局、奖励、时间窗等 JSON */
    @Convert(converter = JsonMapConverter.class)
    @Column(columnDefinition = "CLOB")
    @Builder.Default
    private Map<String, Object> data = new HashMap<>();
}
