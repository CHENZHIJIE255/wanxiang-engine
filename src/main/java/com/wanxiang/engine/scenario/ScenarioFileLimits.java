package com.wanxiang.engine.scenario;

import com.wanxiang.engine.service.store.FileStore;

import java.nio.file.Path;

/** 剧本静态文件大小上限：防止恶意/超大 JSON、Markdown、promptExtras 撑大内存或数据库。 */
public final class ScenarioFileLimits {

    public static final long MAX_JSON_BYTES = 2L * 1024 * 1024;
    public static final long MAX_TEXT_BYTES = 1024L * 1024;

    private ScenarioFileLimits() {}

    public static void checkJson(FileStore fileStore, Path file, String label) {
        check(fileStore, file, MAX_JSON_BYTES, label);
    }

    public static void checkText(FileStore fileStore, Path file, String label) {
        check(fileStore, file, MAX_TEXT_BYTES, label);
    }

    public static void check(FileStore fileStore, Path file, long maxBytes, String label) {
        if (fileStore == null || file == null || !fileStore.isRegularFile(file)) return;
        try {
            long size = fileStore.size(file);
            if (size > maxBytes) {
                throw new IllegalArgumentException(label + " exceeds " + maxBytes + " bytes limit (" + size + " bytes)");
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Failed to inspect " + label + ": " + e.getMessage(), e);
        }
    }

    public static String readText(FileStore fileStore, Path file, String label) throws Exception {
        checkText(fileStore, file, label);
        return fileStore.readString(file);
    }
}
