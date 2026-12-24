package com.wanxiang.engine.service.state;

import com.wanxiang.engine.domain.actor.Actor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 临时角色（路人模板派生）专属 data 读写契约：
 * - 收口 transient / createdTurn / lastSeenTurn / template 等临时角色字段；
 * - 不向调用方暴露原始 Map，写入统一经过领域方法。
 */
public final class TransientActorData {

    private final Actor actor;
    private final ActorData base;

    public TransientActorData(Actor actor) {
        if (actor == null) throw new IllegalArgumentException("Actor is required");
        this.actor = actor;
        this.base = ActorData.of(actor);
    }

    public static TransientActorData of(Actor actor) {
        return new TransientActorData(actor);
    }

    public boolean transientActor() {
        return base.transientActor();
    }

    public String templateId() {
        return string(raw().get("template"));
    }

    public int createdTurn() {
        return num(raw().get("createdTurn"), 0);
    }

    public int lastSeenTurn() {
        return num(raw().get("lastSeenTurn"), 0);
    }

    public List<String> aliases() {
        return base.aliases();
    }

    public boolean addAlias(String alias) {
        return base.addAlias(alias);
    }

    /** 标记为临时角色并记录创建/最近出现回合。 */
    public void markTransient(int turn) {
        Map<String, Object> data = mutableRaw();
        data.put("transient", true);
        data.put("createdTurn", turn);
        data.put("lastSeenTurn", turn);
    }

    public void touchSeen(int turn) {
        mutableRaw().put("lastSeenTurn", turn);
    }

    /** 登记新临时角色：写入 role、模板与临时角色时间戳。 */
    public void initialize(String role, int turn, String templateId) {
        Map<String, Object> data = mutableRaw();
        if (role != null) data.put("role", role);
        markTransient(turn);
        if (templateId != null && !templateId.isBlank()) data.put("template", templateId);
    }

    private Map<String, Object> raw() {
        Map<String, Object> data = actor.getData();
        return data == null ? Map.of() : data;
    }

    private Map<String, Object> mutableRaw() {
        Map<String, Object> data = actor.getData();
        if (data == null) {
            data = new LinkedHashMap<>();
            actor.setData(data);
        }
        return data;
    }

    private static String string(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static int num(Object value, int fallback) {
        if (value instanceof Number n) return n.intValue();
        if (value != null) {
            try {
                return Integer.parseInt(String.valueOf(value).trim());
            } catch (Exception ignored) { }
        }
        return fallback;
    }
}
