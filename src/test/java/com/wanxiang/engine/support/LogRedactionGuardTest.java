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
                Path.of("src/main/java/com/wanxiang/engine/service/turn/TurnFactToolLoop.java"),
                Path.of("src/main/java/com/wanxiang/engine/service/turn/TurnReviewStageService.java"));
        int checked = 0;
        for (Path file : files) {
            String source = Files.readString(file);
            String[] lines = source.split("\\R");
            for (int i = 0; i < lines.length; i++) {
                if (!lines[i].contains("log.warn(") && !lines[i].contains("log.info(")) continue;
                // 日志语句可能跨多行：累积到语句结束的分号再检查是否包含模型原文与脱敏调用
                StringBuilder statement = new StringBuilder(lines[i]);
                int j = i;
                while (!statement.toString().trim().endsWith(";") && j + 1 < lines.length) {
                    statement.append('\n').append(lines[++j]);
                }
                String text = statement.toString();
                if (!text.contains("raw.substring") && !text.contains("snippet(lastFactRaw)")
                        && !text.contains("review.toString") && !text.contains("review2.toString")) continue;
                checked++;
                assertTrue(text.contains("redactForLog") || text.contains("LogRedactor"),
                        file + " 的模型原文日志必须经过脱敏：" + text.trim());
            }
        }
        assertTrue(checked > 0, "应至少扫描到模型原文日志点");
    }
}
