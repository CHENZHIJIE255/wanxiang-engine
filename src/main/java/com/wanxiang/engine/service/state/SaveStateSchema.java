package com.wanxiang.engine.service.state;

import com.wanxiang.engine.domain.state.SaveState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * SaveState.data 内部状态 schema 版本、校验与迁移入口：
 * - 版本号保存在 SaveState.data.stateVersion，与快照文件 schemaVersion 相互独立；
 * - 旧存档缺失版本号按 v0 处理，读档/恢复/初始化时统一 normalize 到当前版本；
 * - 高于当前支持版本的状态必须显式拒绝，避免新存档被旧代码误降级。
 */
public final class SaveStateSchema {

    public static final String VERSION_KEY = "stateVersion";
    public static final int CURRENT_VERSION = 1;
    public static final int LEGACY_VERSION = 0;

    private static final List<String> INT_FIELDS = List.of("turnNo", "nodeOrd");
    private static final List<String> MAP_FIELDS = List.of(
            "flags", "npcStatus", "partyStatus", "threatProgress", "agendaProgress",
            "customPlayer", "intents", "pendingProposals", "entry");
    private static final List<String> LIST_FIELDS = List.of(
            "inventory", "initialInventory", "facts", "party", "visitedRegions",
            "anchorsFired", "recentTurns", "lastOptions", "initialBeliefs");
    private static final List<String> STRING_FIELDS = List.of(
            "activeArc", "location", "lastScene", "lastNarration", "summary", "ending",
            "scenarioName", "scenarioKey");

    private SaveStateSchema() {}

    public static int versionOf(SaveState st) {
        return versionOf(st == null ? null : st.getData());
    }

    public static int versionOf(Map<String, Object> data) {
        if (data == null) return LEGACY_VERSION;
        Object raw = data.get(VERSION_KEY);
        if (raw == null) return LEGACY_VERSION;
        if (raw instanceof Number n) return n.intValue();
        if (raw instanceof String s && !s.isBlank()) {
            try {
                return Integer.parseInt(s.trim());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Invalid save state version: " + s);
            }
        }
        throw new IllegalArgumentException("Invalid save state version: " + raw);
    }

    /**
     * 校验版本上限并原地迁移到当前版本；返回是否修改了 data。
     * 未来版本或不合法版本号会抛出 IllegalArgumentException。
     */
    public static boolean normalize(SaveState st) {
        if (st == null) return false;
        Map<String, Object> data = st.getData();
        boolean changed = false;
        if (data == null) {
            data = new LinkedHashMap<>();
            st.setData(data);
            changed = true;
        }
        return normalizeData(data) || changed;
    }

    /** 对独立 data Map（例如只读快照视图）执行同一套版本校验与迁移。 */
    public static boolean normalizeData(Map<String, Object> data) {
        if (data == null) return false;
        boolean changed = false;
        int version = versionOf(data);
        if (version > CURRENT_VERSION) {
            throw new IllegalArgumentException("Unsupported save state version " + version
                    + " (supported up to " + CURRENT_VERSION + ")");
        }
        if (version < CURRENT_VERSION) {
            if (version < 1) changed |= migrateV0ToV1(data);
        }
        Object current = data.get(VERSION_KEY);
        if (!(current instanceof Integer i) || i != CURRENT_VERSION) {
            data.put(VERSION_KEY, CURRENT_VERSION);
            changed = true;
        }
        return changed;
    }

    private static boolean migrateV0ToV1(Map<String, Object> data) {
        boolean changed = false;
        for (String key : INT_FIELDS) {
            if (!data.containsKey(key)) continue;
            Object raw = data.get(key);
            if (raw instanceof Integer) continue;
            int value = toInt(raw, 0);
            data.put(key, value);
            changed = true;
        }
        for (String key : MAP_FIELDS) {
            if (!data.containsKey(key)) continue;
            Object raw = data.get(key);
            if (raw instanceof Map<?, ?>) continue;
            data.put(key, new LinkedHashMap<String, Object>());
            changed = true;
        }
        for (String key : LIST_FIELDS) {
            if (!data.containsKey(key)) continue;
            Object raw = data.get(key);
            if (raw instanceof List<?>) continue;
            data.put(key, new ArrayList<>());
            changed = true;
        }
        for (String key : STRING_FIELDS) {
            if (!data.containsKey(key)) continue;
            Object raw = data.get(key);
            if (raw == null || raw instanceof String) continue;
            data.put(key, String.valueOf(raw));
            changed = true;
        }
        return changed;
    }

    private static int toInt(Object raw, int fallback) {
        if (raw instanceof Number n) return n.intValue();
        if (raw != null) {
            try {
                return Integer.parseInt(String.valueOf(raw).trim());
            } catch (NumberFormatException ignored) { }
        }
        return fallback;
    }
}
