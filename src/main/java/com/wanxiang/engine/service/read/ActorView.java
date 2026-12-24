package com.wanxiang.engine.service.read;

import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.service.state.ActorData;

import java.util.List;
import java.util.Map;

/**
 * 只读角色视图：由 Reader 从实体生成独立 data 副本，不暴露 JPA Entity。
 * 当前 impression / relation 仍由 KnowledgeService / ActorImpressionResolver 单独读取。
 */
public final class ActorView {

    private final String id;
    private final ActorKind kind;
    private final Control control;
    private final String name;
    private final ActorData data;

    ActorView(String id, ActorKind kind, Control control, String name, ActorData data) {
        this.id = id;
        this.kind = kind;
        this.control = control;
        this.name = name;
        this.data = data == null ? ActorData.snapshot(Map.of()) : data;
    }

    public String id() {
        return id;
    }

    public ActorKind kind() {
        return kind;
    }

    public Control control() {
        return control;
    }

    public String name() {
        return name;
    }

    /** 视图内独立 data 副本；写方法只影响当前视图副本，不会回写数据库实体。 */
    public ActorData data() {
        return data;
    }

    public String publicName() {
        return data.publicName();
    }

    public String role() {
        return data.role();
    }

    public String regionId() {
        return data.regionId();
    }

    public List<String> aliases() {
        return data.aliases();
    }

    public boolean known() {
        return data.known();
    }

    public boolean transientActor() {
        return data.transientActor();
    }

    public boolean remote() {
        return data.remote();
    }

    public String templateId() {
        return data.templateId();
    }

    public Map<String, Object> publicInfo() {
        return data.publicInfo();
    }

    public Map<String, Object> secretInfo() {
        return data.secretInfo();
    }

    public Map<String, Object> cover() {
        return data.cover();
    }
}
