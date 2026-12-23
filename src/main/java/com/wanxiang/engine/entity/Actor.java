package com.wanxiang.engine.entity;

import com.wanxiang.engine.convert.JsonMapConverter;
import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 角色 / 派系 / 地区 共用一张表。
 * 静态种子数据可来自剧本包，运行时状态副本在存档库里。
 */
@Entity
@Table(name = "actors", indexes = {
        @Index(name = "idx_actor_kind", columnList = "kind"),
        @Index(name = "idx_actor_name", columnList = "name")
})
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class Actor {

    /** 随机 ID：c_xxx 个人 / f_xxx 派系 / r_xxx 地区 */
    @Id
    @Column(length = 16)
    private String id;

    /** 类型 */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ActorKind kind;

    /** 显示名，可改；引用一律用 id */
    @Column(nullable = false, length = 64)
    private String name;

    /** 谁控制；派系、地区为 null */
    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private Control control;

    /** 继承的模板 ID 列表（物种 / 文化 / 职业） */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "actor_templates", joinColumns = @JoinColumn(name = "actor_id"))
    @Column(name = "template_id", length = 16)
    @Builder.Default
    private List<String> templates = new ArrayList<>();

    /**
     * 结构化杂项，JSON 列：
     * path / stats / items / values / motives / constraints / examples(短)
     */
    @Convert(converter = JsonMapConverter.class)
    @Column(columnDefinition = "CLOB")
    @Builder.Default
    private Map<String, Object> data = new HashMap<>();

    /** 乐观锁，防止同一回合并发改同一个角色 */
    @Version
    private Long version;
}
