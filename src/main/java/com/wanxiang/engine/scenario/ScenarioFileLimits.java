package com.wanxiang.engine.scenario;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** 剧本静态文件大小上限：防止恶意/超大 JSON、Markdown、promptExtras 撑大内存或数据库。 */
public final class ScenarioFileLimits {

    public static final long MAX_JSON_BYTES = 2L * 1024 * 1024;
    public static final long MAX_TEXT_BYTES = 1024L * 1024;

    private ScenarioFileLimits() {}

    public static void checkJson(Path file, String label) {
        check(file, MAX_JSON_BYTES, label);
    }

    public static void checkText(Path file, String label) {
        check(file, MAX_TEXT_BYTES, label);
    }

    public static void check(Path file, long maxBytes, String label) {
        if (file == null || !Files.isRegularFile(file)) return;
        try {
            long size = Files.size(file);
            if (size > maxBytes) {
                throw new IllegalArgumentException(label + " exceeds " + maxBytes + " bytes limit (" + size + " bytes)");
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("Failed to inspect " + label + ": " + e.getMessage(), e);
        }
    }

    public static String readText(Path file, String label) throws IOException {
        checkText(file, label);
        return Files.readString(file, StandardCharsets.UTF_8);
    }
}
