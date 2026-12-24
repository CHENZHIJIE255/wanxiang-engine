package com.wanxiang.engine.boot;

import com.wanxiang.engine.service.store.FileStore;
import com.wanxiang.engine.service.store.LocalFileStore;

import java.nio.file.Path;

/**
 * 旧版数据库文件名迁移：data/lingdi.mv.db -> data/wanxiang.mv.db（以及 .trace.db）。
 * 仅当新库不存在且旧库存在时复制，保留旧文件作为只读备份，不覆盖任何已有新库。
 */
public final class LegacyDataMigration {

    private LegacyDataMigration() {}

    public static Path migrateIfNeeded(Path dbPath) throws Exception {
        return migrateIfNeeded(dbPath, new LocalFileStore());
    }

    /**
     * @param dbPath 当前 H2 数据库文件前缀（不含 .mv.db），例如 .../data/wanxiang
     * @return 迁移后的 .mv.db 路径；无需迁移时返回 null
     */
    static Path migrateIfNeeded(Path dbPath, FileStore fileStore) throws Exception {
        if (dbPath == null) return null;
        Path base = dbPath.toAbsolutePath().normalize();
        Path fileName = base.getFileName();
        if (fileName == null) return null;
        String name = fileName.toString();
        if (!name.endsWith("wanxiang")) return null;
        Path dir = base.getParent();
        if (dir == null) return null;
        String legacyName = name.substring(0, name.length() - "wanxiang".length()) + "lingdi";
        Path target = dir.resolve(name + ".mv.db");
        Path legacy = dir.resolve(legacyName + ".mv.db");
        if (fileStore.exists(target) || !fileStore.exists(legacy)) return null;
        fileStore.createDirectories(dir);
        copyAtomically(fileStore, legacy, target);
        Path legacyTrace = dir.resolve(legacyName + ".trace.db");
        Path targetTrace = dir.resolve(name + ".trace.db");
        if (fileStore.exists(legacyTrace) && !fileStore.exists(targetTrace)) {
            copyAtomically(fileStore, legacyTrace, targetTrace);
        }
        return target;
    }

    static Path legacyFilePath(Path dbPath) {
        Path base = dbPath.toAbsolutePath().normalize();
        String name = base.getFileName().toString();
        if (!name.endsWith("wanxiang")) return null;
        String legacyName = name.substring(0, name.length() - "wanxiang".length()) + "lingdi";
        return base.resolveSibling(legacyName + ".mv.db");
    }

    private static void copyAtomically(FileStore fileStore, Path source, Path target) throws Exception {
        Path tmp = target.resolveSibling("." + target.getFileName() + ".migrating");
        fileStore.copy(source, tmp, true);
        try {
            fileStore.move(tmp, target, true, true);
        } finally {
            fileStore.deleteIfExists(tmp);
        }
    }
}
