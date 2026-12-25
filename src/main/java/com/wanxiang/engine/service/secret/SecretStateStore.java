package com.wanxiang.engine.service.secret;

import com.wanxiang.engine.domain.secret.SecretClaim;
import com.wanxiang.engine.domain.secret.SecretExposure;
import com.wanxiang.engine.domain.secret.SecretKnowledgeEntry;
import com.wanxiang.engine.domain.state.SaveState;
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
 * - secretClaims：未经证实的玩家秘密指控。
 * 其他组件不再直接操作这些 data key；secret 领域 key 不进入通用 SaveStateData 门面。
 */
@Component
public class SecretStateStore {

    public static final String KEY_EXPOSURES = "secretExposures";
    public static final String KEY_KNOWLEDGE_LOG = "secretKnowledgeLog";
    public static final String KEY_CLAIMS = "secretClaims";
    static final int MAX_EXPOSURES = 60;

    // ================= secretExposures =================

    public List<SecretExposure> exposures(SaveState st) {
        List<SecretExposure> out = new ArrayList<>();
        if (st == null || st.getData() == null) return out;
        if (st.getData().get(KEY_EXPOSURES) instanceof List<?> old) {
            for (Object o : old) if (o instanceof Map<?, ?> m) {
                SecretExposure exposure = SecretExposure.fromMap(m);
                if (exposure != null) out.add(exposure);
            }
        }
        return out;
    }

    /** 合并新 exposure：同一 turn + secretId + revealedBy 覆盖旧条目，并裁剪到最近 60 条展示 */
    public List<SecretExposure> mergedExposures(SaveState st, List<SecretExposure> fresh) {
        List<SecretExposure> merged = exposures(st);
        Set<String> freshKeys = new LinkedHashSet<>();
        if (fresh != null) for (SecretExposure e : fresh) if (e != null) freshKeys.add(e.key());
        merged.removeIf(e -> freshKeys.contains(e.key()));
        if (fresh != null) for (SecretExposure e : fresh) if (e != null) merged.add(e);
        if (merged.size() > MAX_EXPOSURES) {
            merged = new ArrayList<>(merged.subList(merged.size() - MAX_EXPOSURES, merged.size()));
        }
        return merged;
    }

    public void putMergedExposures(SaveState st, List<SecretExposure> fresh) {
        if (st == null || st.getData() == null) return;
        List<Map<String, Object>> stored = new ArrayList<>();
        for (SecretExposure e : mergedExposures(st, fresh)) stored.add(e.toMap());
        st.getData().put(KEY_EXPOSURES, stored);
    }

    public Set<String> exposureHeardSecretIds(SaveState st, String actorId, int skipTurn) {
        Set<String> out = new LinkedHashSet<>();
        if (st == null || actorId == null || st.getData() == null) return out;
        for (SecretExposure e : exposures(st)) {
            if (e.secretId().isBlank()) continue;
            if (skipTurn >= 0 && e.turn() == skipTurn) continue;
            if (e.heardBy().contains(actorId)) out.add(e.secretId());
        }
        return out;
    }

    // ================= secretKnowledgeLog =================

    public List<SecretKnowledgeEntry> knowledgeLog(SaveState st, String actorId) {
        List<SecretKnowledgeEntry> out = new ArrayList<>();
        if (st == null || actorId == null || st.getData() == null) return out;
        if (!(st.getData().get(KEY_KNOWLEDGE_LOG) instanceof Map<?, ?> log)) return out;
        Object mine = log.get(actorId);
        if (!(mine instanceof List<?> l)) return out;
        for (Object o : l) if (o instanceof Map<?, ?> m) {
            SecretKnowledgeEntry entry = SecretKnowledgeEntry.fromMap(m);
            if (entry != null) out.add(entry);
        }
        return out;
    }

    public boolean hasKnowledgeLog(SaveState st, String actorId, String secretId) {
        if (secretId == null) return false;
        for (SecretKnowledgeEntry e : knowledgeLog(st, actorId)) {
            if (secretId.equals(e.secretId())) return true;
        }
        return false;
    }

    /** 追加角色知识日志 */
    public void appendKnowledgeEntry(SaveState st, String actorId, SecretKnowledgeEntry entry) {
        if (st == null || st.getData() == null || actorId == null || actorId.isBlank() || entry == null) return;
        Map<String, Object> log = new LinkedHashMap<>();
        if (st.getData().get(KEY_KNOWLEDGE_LOG) instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> e : m.entrySet()) {
                List<Map<String, Object>> entries = new ArrayList<>();
                if (e.getValue() instanceof List<?> l) {
                    for (Object o : l) if (o instanceof Map<?, ?> em) entries.add(copyMap(em));
                }
                log.put(String.valueOf(e.getKey()), entries);
            }
        }
        List<Map<String, Object>> entries = new ArrayList<>();
        if (log.get(actorId) instanceof List<?> l) {
            for (Object o : l) if (o instanceof Map<?, ?> em) entries.add(copyMap(em));
        }
        entries.add(entry.toMap());
        log.put(actorId, entries);
        st.getData().put(KEY_KNOWLEDGE_LOG, log);
    }

    public Set<String> logSecretIds(SaveState st, String actorId) {
        Set<String> out = new LinkedHashSet<>();
        for (SecretKnowledgeEntry e : knowledgeLog(st, actorId)) {
            if (!e.secretId().isBlank()) out.add(e.secretId());
        }
        return out;
    }

    // ================= secretClaims =================

    public List<SecretClaim> claims(SaveState st) {
        List<SecretClaim> out = new ArrayList<>();
        if (st == null || st.getData() == null) return out;
        if (st.getData().get(KEY_CLAIMS) instanceof List<?> old) {
            for (Object o : old) if (o instanceof Map<?, ?> m) {
                SecretClaim claim = SecretClaim.fromMap(m);
                if (claim != null) out.add(claim);
            }
        }
        return out;
    }

    public void putClaims(SaveState st, List<SecretClaim> claims) {
        if (st == null || st.getData() == null) return;
        List<Map<String, Object>> out = new ArrayList<>();
        if (claims != null) {
            for (SecretClaim claim : claims) {
                if (claim != null) out.add(claim.toMap());
            }
        }
        st.getData().put(KEY_CLAIMS, out);
    }

    // ================= reset =================

    public void clearAll(SaveState st) {
        if (st == null || st.getData() == null) return;
        st.getData().remove(KEY_EXPOSURES);
        st.getData().remove(KEY_KNOWLEDGE_LOG);
        st.getData().remove(KEY_CLAIMS);
    }

    // ================= 工具 =================

    public static List<String> stringList(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List<?> l) for (Object v : l) if (v != null) out.add(String.valueOf(v));
        return out;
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
