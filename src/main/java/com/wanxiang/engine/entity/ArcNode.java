package com.wanxiang.engine.entity;

import com.wanxiang.engine.convert.JsonMapConverter;
import jakarta.persistence.*;
import lombok.*;

import java.util.HashMap;
import java.util.Map;

/** 支线节点：按 ord 顺序推进 */
@Entity
@Table(name = "arc_nodes", indexes = @Index(name = "idx_node_arc", columnList = "arcId"))
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class ArcNode {

    @Id
    @Column(length = 16)
    private String id;

    @Column(nullable = false, length = 16)
    private String arcId;

    private int ord;

    /** 触发条件：place / time / flags */
    @Convert(converter = JsonMapConverter.class)
    @Column(columnDefinition = "CLOB")
    @Builder.Default
    private Map<String, Object> trigger = new HashMap<>();

    @Column(columnDefinition = "CLOB")
    private String scene;

    /** 附加 JSON：options(选项列表)等 */
    @Column(columnDefinition = "CLOB")
    private String raw;
}
