package com.wanxiang.engine.support;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 防止后续把模型原始输出/审校内容直接写入 SLF4J 应用日志而绕过 LogRedactor。 */
class LogRedactionGuardTest {

    @Test
    void modelRawOutputLogSitesMustRedactBeforeLogging() throws Exception {
        List<Path> files = List.of(
                Path.of("src/main/java/com/wanxiang/engine/service/turn/ReviewOrchestrator.java"),
                Path.of("src/main/java/com/wanxiang/engine/service/turn/TurnFactStageService.java"),
                Path.of("src/main/java/com/wanxiang/engine/service/turn/TurnReviewStageService.java"));
        int checked = 0;
        for (Path file : files) {
            String source = Files.readString(file);
            for (String line : source.split("\\R")) {
                if (!line.contains("log.warn(") && !line.contains("log.info(")) continue;
                if (!line.contains("raw.substring") && !line.contains("snippet(lastFactRaw)")
                        && !line.contains("review.toString") && !line.contains("review2.toString")) continue;
                checked++;
                assertTrue(line.contains("redactForLog") || line.contains("LogRedactor"),
                        file + " 的模型原文日志必须经过脱敏：" + line.trim());
            }
        }
        assertTrue(checked > 0, "应至少扫描到模型原文日志点");
    }
}
