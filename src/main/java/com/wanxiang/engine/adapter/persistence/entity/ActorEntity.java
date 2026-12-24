package com.wanxiang.engine.adapter.persistence.entity;

import com.wanxiang.engine.adapter.persistence.JsonMapConverter;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** actors 表的 JPA 实体；领域模型为 domain.actor.Actor。 */
@Entity
@Table(name = "actors", indexes = {
        @Index(name = "idx_actor_kind", columnList = "kind"),
        @Index(name = "idx_actor_name", columnList = "name")
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ActorEntity {

    @Id
    @Column(length = 16)
    private String id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ActorKind kind;

    @Column(nullable = false, length = 64)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private Control control;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "actor_templates", joinColumns = @JoinColumn(name = "actor_id"))
    @Column(name = "template_id", length = 16)
    @Builder.Default
    private List<String> templates = new ArrayList<>();

    @Convert(converter = JsonMapConverter.class)
    @Column(columnDefinition = "CLOB")
    @Builder.Default
    private Map<String, Object> data = new HashMap<>();

    @Version
    private Long version;
}
