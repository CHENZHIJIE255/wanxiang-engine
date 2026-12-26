package com.wanxiang.engine.service.state;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.actor.ActorCombatProfile;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 角色动态 data 的类型化读取契约：
 * - 收口 publicName / known / transient / aliases / regionId / parentId / remote 等常用 key；
 * - 读取返回标量默认值或副本，避免外部直接操作原始 Map。
 */
@Slf4j
public final class ActorData {

    private final Actor actor;
    private final Map<String, Object> snapshot;

    public ActorData(Actor actor) {
        if (actor == null) throw new IllegalArgumentException("Actor is required");
        this.actor = actor;
        this.snapshot = null;
    }

    private ActorData(Map<String, Object> snapshot) {
        this.actor = null;
        this.snapshot = snapshot == null ? new LinkedHashMap<>() : copyMap(snapshot);
    }

    public static ActorData of(Actor actor) {
        return new ActorData(actor);
    }

    /** 只读视图用的独立 data 副本；写方法只影响该副本，不会回写实体。 */
    public static ActorData snapshot(Map<String, Object> data) {
        return new ActorData(data);
    }

    public String publicName() {
        return string(raw().get("publicName"));
    }

    public Map<String, Object> publicInfo() {
        return map(raw().get("publicInfo"));
    }

    public boolean hasPublicInfo() {
        return raw().get("publicInfo") instanceof Map<?, ?>;
    }

    public Map<String, Object> secretInfo() {
        return map(raw().get("secretInfo"));
    }

    public boolean hasSecretInfo() {
        return raw().get("secretInfo") instanceof Map<?, ?>;
    }

    public String role() {
        return string(raw().get("role"));
    }

    public String gender() {
        return string(raw().get("gender"));
    }

    public String age() {
        return string(raw().get("age"));
    }

    public String appearance() {
        return string(raw().get("appearance"));
    }

    public List<String> abilities() {
        return stringList(raw().get("abilities"));
    }

    /** 角色卡物品只暴露名称用于提示词展示。 */
    public List<String> itemNames() {
        if (!(raw().get("items") instanceof List<?> items)) return new ArrayList<>();
        List<String> names = new ArrayList<>(items.size());
        for (Object o : items) {
            if (o instanceof Map<?, ?> im && im.get("name") != null) names.add(String.valueOf(im.get("name")));
        }
        return names;
    }

    public Map<String, Object> motives() {
        return map(raw().get("motives"));
    }

    public String templateId() {
        return string(raw().get("template"));
    }

    public Map<String, Object> agenda() {
        return map(raw().get("agenda"));
    }

    /** 角色卡私有字段快照：只暴露固定白名单 key，并深拷贝嵌套结构。 */
    public Map<String, Object> cardFields() {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String key : List.of("gender", "age", "appearance", "abilities", "items", "motives", "constraints", "cover")) {
            Object value = raw().get(key);
            if (value != null) out.put(key, copyValue(value));
        }
        return out;
    }

    public List<String> constraints() {
        return stringList(raw().get("constraints"));
    }

    public String regionId() {
        return string(raw().get("regionId"));
    }

    public String parentId() {
        return string(raw().get("parentId"));
    }

    public String currency() {
        return string(raw().get("currency"));
    }

    public List<String> aliases() {
        return stringList(raw().get("aliases"));
    }

    /** 追加别名；返回是否新增。写入前会清理空白别名并避免重复。 */
    public boolean addAlias(String alias) {
        if (alias == null || alias.isBlank()) return false;
        String value = alias.trim();
        List<String> existing = new ArrayList<>();
        for (String a : aliases()) {
            if (a != null && !a.isBlank()) existing.add(a);
        }
        if (existing.contains(value)) return false;
        existing.add(value);
        mutableRaw().put("aliases", existing);
        return true;
    }

    public List<String> commonKnowledge() {
        return stringList(raw().get("commonKnowledge"));
    }

    public boolean known() {
        return bool(raw().get("known"));
    }

    public boolean transientActor() {
        return bool(raw().get("transient"));
    }

    public boolean remote() {
        if (bool(raw().get("remote"))) return true;
        return role().contains("远程");
    }

    public Map<String, Object> cover() {
        return map(raw().get("cover"));
    }

    public Map<String, Object> state() {
        return map(raw().get("state"));
    }

    public Map<String, Object> stats() {
        return map(raw().get("stats"));
    }

    /** 角色 stats 的整数视图（typed value，仅转换可解析的整数值）；战斗属性快照从这里构建。 */
    public Map<String, Integer> integerStats() {
        Map<String, Integer> values = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : stats().entrySet()) {
            if (entry.getKey() == null || entry.getKey().isBlank() || entry.getValue() == null) continue;
            int value;
            if (entry.getValue() instanceof Number n) {
                value = n.intValue();
            } else {
                try {
                    value = Integer.parseInt(String.valueOf(entry.getValue()).trim());
                } catch (NumberFormatException ignored) {
                    continue;
                }
            }
            values.put(entry.getKey(), value);
        }
        return values;
    }

    /** 长期战斗状态；首次使用时从角色卡 stats.hp 推导满 HP。 */
    public ActorCombatProfile combatProfile() {
        Object stored = raw().get("combatProfile");
        if (stored instanceof Map<?, ?> m) {
            try {
                return ActorCombatProfile.fromMap(m);
            } catch (Exception e) {
                log.warn("忽略损坏的 combatProfile，按 stats 重新初始化：{}", e.getMessage());
            }
        }
        return ActorCombatProfile.fromStats(stats());
    }

    public void combatProfile(ActorCombatProfile profile) {
        if (profile == null) mutableRaw().remove("combatProfile");
        else mutableRaw().put("combatProfile", profile.toMap());
    }

    public String persona() {
        return string(raw().get("persona"));
    }

    public String examples() {
        return string(raw().get("examples"));
    }

    public List<Map<String, Object>> relations() {
        return mapList(raw().get("relations"));
    }

    public Map<String, Object> impressions() {
        return map(raw().get("impressions"));
    }

    /** 顶层副本：供需要完整角色 data 写入/序列化（如主角卡文件）的调用方使用。 */
    public Map<String, Object> toMapCopy() {
        return new LinkedHashMap<>(raw());
    }

    private Map<String, Object> raw() {
        if (snapshot != null) return snapshot;
        Map<String, Object> data = actor.getData();
        return data == null ? Map.of() : data;
    }

    private Map<String, Object> mutableRaw() {
        if (snapshot != null) return snapshot;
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

    private static boolean bool(Object value) {
        return Boolean.TRUE.equals(value);
    }

    private static List<String> stringList(Object raw) {
        if (!(raw instanceof List<?> list)) return new ArrayList<>();
        List<String> out = new ArrayList<>(list.size());
        for (Object o : list) if (o != null) out.add(String.valueOf(o));
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object raw) {
        if (!(raw instanceof Map<?, ?> m)) return new LinkedHashMap<>();
        return new LinkedHashMap<>((Map<String, Object>) m);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> mapList(Object raw) {
        if (!(raw instanceof List<?> list)) return new ArrayList<>();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object o : list) {
            if (o instanceof Map<?, ?> m) out.add(new LinkedHashMap<>((Map<String, Object>) m));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> copyMap(Map<?, ?> source) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (source == null) return out;
        for (Map.Entry<?, ?> e : source.entrySet()) out.put(String.valueOf(e.getKey()), copyValue(e.getValue()));
        return out;
    }

    private static Object copyValue(Object value) {
        if (value instanceof Map<?, ?> m) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : m.entrySet()) out.put(String.valueOf(e.getKey()), copyValue(e.getValue()));
            return out;
        }
        if (value instanceof List<?> list) {
            List<Object> out = new ArrayList<>(list.size());
            for (Object o : list) out.add(copyValue(o));
            return out;
        }
        return value;
    }
}
