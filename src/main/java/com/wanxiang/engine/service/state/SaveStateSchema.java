package com.wanxiang.engine.service.state;

import com.wanxiang.engine.domain.state.SaveState;

import java.util.Map;

/**
 * SaveState.data 内部状态 schema 版本校验入口：
 * - 版本号保存在 SaveState.data.stateVersion，与快照文件 schemaVersion 相互独立；
 * - 只接受当前版本；缺失、旧版本或未来版本均显式拒绝，避免混入不兼容存档。
 */
public final class SaveStateSchema {

    public static final String VERSION_KEY = "stateVersion";
    public static final int CURRENT_VERSION = 1;

    private SaveStateSchema() {}

    public static int versionOf(SaveState st) {
        if (st == null) throw new IllegalArgumentException("Save state is required");
        return versionOf(st.getData());
    }

    public static int versionOf(Map<String, Object> data) {
        if (data == null) throw new IllegalArgumentException("Save state data is required");
        Object raw = data.get(VERSION_KEY);
        if (!(raw instanceof Number n)) {
            throw new IllegalArgumentException("Invalid save state version: " + raw);
        }
        return n.intValue();
    }

    /** 校验存档状态版本为当前版本；返回是否修改了 data（当前恒为 false）。 */
    public static boolean normalize(SaveState st) {
        if (st == null) return false;
        normalizeData(st.getData());
        return false;
    }

    /** 对独立 data Map（例如只读快照视图）执行同一套版本校验。 */
    public static boolean normalizeData(Map<String, Object> data) {
        int version = versionOf(data);
        if (version != CURRENT_VERSION) {
            throw new IllegalArgumentException("Unsupported save state version " + version
                    + " (expected " + CURRENT_VERSION + ")");
        }
        return false;
    }
}
