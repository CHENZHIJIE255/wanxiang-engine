package com.wanxiang.engine.service.secret;

import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.StateData;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 存档 data 中秘密相关状态的唯一读写入口（Store / Repository）：
 * - secretKnowledgeLog：角色级 append-only 知识主数据源；
 * - secretExposure：本回合/最近暴露展示与审计台账（最多保留 60 条）；
 * - secretKnowledge：兼容旧存档与快速查询的派生缓存（由知识日志同步）；
 * - secretClaims：未经证实的玩家秘密指控。
 * 其他组件不再直接操作这些 data key；secret 领域 key 不进入通用 SaveStateData 门面。
 */
@Component
public class SecretStateStore {

    public static final String KEY_EXPOSURES = "secretExposures";
    public static final String KEY_KNOWLEDGE_LOG = "secretKnowledgeLog";
    public static final String KEY_KNOWLEDGE = "secretKnowledge";
    public static final String KEY_LEGACY_MIGRATED = "secretLegacyMigrated";
    public static final String KEY_CLAIMS = "secretClaims";
    static final int MAX_EXPOSURES = 60;

    // ================= secretExposures =================

    public List<Map<String, Object>> exposures(SaveState st) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (st == null || st.getData() == null) return out;
        if (st.getData().get(KEY_EXPOSURES) instanceof List<?> old) {
            for (Object o : old) if (o instanceof Map<?, ?> m) out.add(copyMap(m));
        }
        return out;
    }

    /** 合并新 exposure：同一 turn + secretId + revealedBy 覆盖旧条目，并裁剪到最近 60 条展示 */
    public List<Map<String, Object>> mergedExposures(SaveState st, List<Map<String, Object>> fresh) {
        List<Map<String, Object>> merged = exposures(st);
        Set<String> freshKeys = new LinkedHashSet<>();
        if (fresh != null) for (Map<String, Object> e : fresh) freshKeys.add(exposureKey(e));
        merged.removeIf(e -> freshKeys.contains(exposureKey(e)));
        if (fresh != null) for (Map<String, Object> e : fresh) merged.add(copyMap(e));
        if (merged.size() > MAX_EXPOSURES) {
            merged = new ArrayList<>(merged.subList(merged.size() - MAX_EXPOSURES, merged.size()));
        }
        return merged;
    }

    public void putMergedExposures(SaveState st, List<Map<String, Object>> fresh) {
        if (st == null || st.getData() == null) return;
        st.getData().put(KEY_EXPOSURES, mergedExposures(st, fresh));
    }

    public Set<String> exposureHeardSecretIds(SaveState st, String actorId, int skipTurn) {
        Set<String> out = new LinkedHashSet<>();
        if (st == null || actorId == null || st.getData() == null) return out;
        for (Map<String, Object> e : exposures(st)) {
            if (e.get("secretId") == null) continue;
            if (skipTurn >= 0 && StateData.num(e.get("turn"), -1) == skipTurn) continue;
            Object heard = e.get("heardBy");
            if (!(heard instanceof List<?> hl)) continue;
            for (Object id : hl) {
                if (id != null && actorId.equals(String.valueOf(id))) { out.add(String.valueOf(e.get("secretId"))); break; }
            }
        }
        return out;
    }

    // ================= secretKnowledgeLog =================

    public List<Map<String, Object>> knowledgeLog(SaveState st, String actorId) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (st == null || actorId == null || st.getData() == null) return out;
        if (!(st.getData().get(KEY_KNOWLEDGE_LOG) instanceof Map<?, ?> log)) return out;
        Object mine = log.get(actorId);
        if (!(mine instanceof List<?> l)) return out;
        for (Object o : l) if (o instanceof Map<?, ?> m) out.add(copyMap(m));
        return out;
    }

    public boolean hasKnowledgeLog(SaveState st, String actorId, String secretId) {
        if (secretId == null) return false;
        for (Map<String, Object> e : knowledgeLog(st, actorId)) {
            if (secretId.equals(String.valueOf(e.get("secretId")))) return true;
        }
        return false;
    }

    /** 追加角色知识日志，并同步 secretKnowledge 兼容缓存 */
    public void appendKnowledgeEntry(SaveState st, String actorId, Map<String, Object> entry) {
        if (st == null || st.getData() == null || actorId == null || actorId.isBlank() || entry == null) return;
        Map<String, Object> log;
        if (st.getData().get(KEY_KNOWLEDGE_LOG) instanceof Map<?, ?> m) {
            log = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : m.entrySet()) {
                List<Map<String, Object>> entries = new ArrayList<>();
                if (e.getValue() instanceof List<?> l) {
                    for (Object o : l) if (o instanceof Map<?, ?> em) entries.add(copyMap(em));
                }
                log.put(String.valueOf(e.getKey()), entries);
            }
        } else {
            log = new LinkedHashMap<>();
        }
        List<Map<String, Object>> entries = new ArrayList<>();
        if (log.get(actorId) instanceof List<?> l) {
            for (Object o : l) if (o instanceof Map<?, ?> em) entries.add(copyMap(em));
        }
        entries.add(copyMap(entry));
        log.put(actorId, entries);
        st.getData().put(KEY_KNOWLEDGE_LOG, log);
        Object sid = entry.get("secretId");
        if (sid != null && !String.valueOf(sid).isBlank()) addKnowledgeCache(st, actorId, String.valueOf(sid));
    }

    public Set<String> logSecretIds(SaveState st, String actorId) {
        Set<String> out = new LinkedHashSet<>();
        for (Map<String, Object> e : knowledgeLog(st, actorId)) {
            if (e.get("secretId") != null) out.add(String.valueOf(e.get("secretId")));
        }
        return out;
    }

    // ================= secretKnowledge（兼容缓存） =================

    public Set<String> knowledgeCacheSecretIds(SaveState st, String actorId) {
        Set<String> out = new LinkedHashSet<>();
        if (st == null || actorId == null || st.getData() == null) return out;
        if (st.getData().get(KEY_KNOWLEDGE) instanceof Map<?, ?> m && m.get(actorId) instanceof List<?> l) {
            for (Object o : l) if (o != null) out.add(String.valueOf(o));
        }
        return out;
    }

    public void addKnowledgeCache(SaveState st, String actorId, String secretId) {
        if (st == null || st.getData() == null || actorId == null || secretId == null) return;
        Map<String, Object> sk;
        if (st.getData().get(KEY_KNOWLEDGE) instanceof Map<?, ?> m) {
            sk = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : m.entrySet()) {
                sk.put(String.valueOf(e.getKey()), new ArrayList<>(stringList(e.getValue())));
            }
        } else {
            sk = new LinkedHashMap<>();
        }
        List<String> list = new ArrayList<>(stringList(sk.get(actorId)));
        if (!list.contains(secretId)) list.add(secretId);
        sk.put(actorId, list);
        st.getData().put(KEY_KNOWLEDGE, sk);
    }

    // ================= secretClaims =================

    public List<Map<String, Object>> claims(SaveState st) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (st == null || st.getData() == null) return out;
        if (st.getData().get(KEY_CLAIMS) instanceof List<?> old) {
            for (Object o : old) if (o instanceof Map<?, ?> m) out.add(copyMap(m));
        }
        return out;
    }

    public void putClaims(SaveState st, List<Map<String, Object>> claims) {
        if (st == null || st.getData() == null) return;
        List<Map<String, Object>> out = new ArrayList<>();
        if (claims != null) {
            for (Map<String, Object> claim : claims) {
                if (claim != null) out.add(copyMap(claim));
            }
        }
        st.getData().put(KEY_CLAIMS, out);
    }

    // ================= reset =================

    public void clearAll(SaveState st) {
        if (st == null || st.getData() == null) return;
        st.getData().remove(KEY_EXPOSURES);
        st.getData().remove(KEY_KNOWLEDGE_LOG);
        st.getData().remove(KEY_KNOWLEDGE);
        st.getData().remove(KEY_LEGACY_MIGRATED);
        st.getData().remove(KEY_CLAIMS);
    }

    public boolean isLegacyMigrated(SaveState st) {
        return st != null && st.getData() != null && Boolean.TRUE.equals(st.getData().get(KEY_LEGACY_MIGRATED));
    }

    public void markLegacyMigrated(SaveState st) {
        if (st != null && st.getData() != null) st.getData().put(KEY_LEGACY_MIGRATED, true);
    }

    // ================= 工具 =================

    public static List<String> stringList(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List<?> l) for (Object v : l) if (v != null) out.add(String.valueOf(v));
        return out;
    }

    private String exposureKey(Map<?, ?> e) {
        return e.get("turn") + "|" + e.get("secretId") + "|" + e.get("revealedBy");
    }

    private static Map<String, Object> copyMap(Map<?, ?> m) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : m.entrySet()) out.put(String.valueOf(e.getKey()), copyValue(e.getValue()));
        return out;
    }

    private static Object copyValue(Object v) {
        if (v instanceof Map<?, ?> m) return copyMap(m);
        if (v instanceof List<?> l) {
            List<Object> out = new ArrayList<>(l.size());
            for (Object o : l) out.add(copyValue(o));
            return out;
        }
        return v;
    }
}
