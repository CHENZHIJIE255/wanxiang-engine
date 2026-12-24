package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.ai.LlmRuntimeConfig;
import com.wanxiang.engine.service.store.FileStore;
import com.wanxiang.engine.support.LogRedactor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 本地错误日志 / 操作日志：以 JSONL 追加写入本地目录（默认 data/logs/）：
 * - error-YYYY-MM-DD.log：API 异常、后台任务异常等错误记录；
 * - activity-YYYY-MM-DD.log：关键操作记录；
 * 不记录 API key、请求正文或角色秘密。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LocalLogService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final DateTimeFormatter TS = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    private static final Pattern LOG_FILE = Pattern.compile("^(?:error|activity)-(\\d{4}-\\d{2}-\\d{2})\\.log$");

    private final ObjectMapper om;
    private final FileStore fileStore;

    @Value("${wanxiang.logs.dir:data/logs}")
    private String logsDir;

    @Value("${wanxiang.logs.retention-days:14}")
    private int retentionDays = 14;

    private volatile LocalDate lastPruned;

    /** 可选：用于精确替换当前配置的 API Key，避免任意格式的 Key 通过异常消息/上下文落盘 */
    @Autowired(required = false)
    private LlmRuntimeConfig runtimeConfig;

    public void error(String category, String message, Throwable error, Map<String, Object> context) {
        String key = currentApiKey();
        Map<String, Object> entry = base("ERROR", category, context);
        entry.put("message", LogRedactor.redact(message == null ? "" : message, key));
        if (error != null) {
            entry.put("errorType", error.getClass().getName());
            StringWriter sw = new StringWriter();
            error.printStackTrace(new PrintWriter(sw));
            String stack = LogRedactor.redact(sw.toString(), key);
            entry.put("stack", stack.length() > 12000 ? stack.substring(0, 12000) + "\n…" : stack);
        }
        append("error-", entry);
    }

    public void warn(String category, String message, Map<String, Object> context) {
        String key = currentApiKey();
        Map<String, Object> entry = base("WARN", category, context);
        entry.put("message", LogRedactor.redact(message == null ? "" : message, key));
        append("error-", entry);
    }

    public void activity(String category, String action, Map<String, Object> details) {
        Map<String, Object> entry = base("INFO", category, details);
        entry.put("action", action == null ? "" : LogRedactor.redact(action, currentApiKey()));
        append("activity-", entry);
    }

    public List<Map<String, Object>> recentErrors(int limit) {
        int max = Math.max(1, Math.min(limit, 500));
        List<Map<String, Object>> out = new ArrayList<>();
        Path file = dir().resolve("error-" + LocalDate.now().format(DAY) + ".log");
        if (!fileStore.isRegularFile(file)) return out;
        try {
            List<String> lines = fileStore.readAllLines(file);
            int from = Math.max(0, lines.size() - max);
            for (int i = from; i < lines.size(); i++) {
                String line = lines.get(i);
                if (line.isBlank()) continue;
                try {
                    Object v = om.readValue(line, Object.class);
                    if (v instanceof Map<?, ?> m) {
                        Map<String, Object> copy = new LinkedHashMap<>();
                        m.forEach((k, val) -> copy.put(String.valueOf(k), val));
                        out.add(copy);
                    }
                } catch (Exception ignored) {
                    // best-effort：单条日志行解析失败时跳过
                }
            }
        } catch (Exception e) {
            log.warn("读取错误日志失败：{}", e.getMessage());
        }
        return out;
    }

    public Path logsDirPath() {
        return dir();
    }

    private Map<String, Object> base(String level, String category, Map<String, Object> context) {
        String key = currentApiKey();
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("time", LocalDateTime.now().format(TS));
        entry.put("level", level);
        entry.put("category", category == null ? "general" : LogRedactor.redact(category, key));
        String requestId = MDC.get("requestId");
        if (requestId != null && !requestId.isBlank()) entry.put("requestId", LogRedactor.redact(requestId, key));
        String turnNo = MDC.get("turnNo");
        if (turnNo != null && !turnNo.isBlank()) entry.putIfAbsent("turnNo", turnNo);
        if (context != null) {
            context.forEach((k, v) -> {
                if (k != null && v != null) entry.put(k, LogRedactor.redactValue(v, key));
            });
        }
        return entry;
    }

    private String currentApiKey() {
        try {
            if (runtimeConfig == null) return null;
            LlmRuntimeConfig.Settings s = runtimeConfig.current();
            return s == null ? null : s.getApiKey();
        } catch (Exception ignored) {
            // best-effort：取不到 API key 时仍使用通用脱敏规则
            return null;
        }
    }

    private synchronized void append(String prefix, Map<String, Object> entry) {
        try {
            Path dir = dir();
            fileStore.createDirectories(dir);
            Path file = dir.resolve(prefix + LocalDate.now().format(DAY) + ".log");
            String line = om.writeValueAsString(LogRedactor.redactValue(entry, currentApiKey())) + "\n";
            fileStore.appendString(file, line);
            pruneOldLogsIfNeeded(dir);
        } catch (Exception e) {
            log.warn("写本地日志失败：{}", LogRedactor.redact(e.getMessage(), currentApiKey()));
        }
    }

    private void pruneOldLogsIfNeeded(Path dir) {
        LocalDate today = LocalDate.now();
        if (today.equals(lastPruned)) return;
        lastPruned = today;
        LocalDate cutoff = today.minusDays(Math.max(1, retentionDays));
        try {
            for (Path file : fileStore.list(dir)) {
                Matcher m = LOG_FILE.matcher(file.getFileName().toString());
                if (!m.matches()) continue;
                try {
                    LocalDate date = LocalDate.parse(m.group(1), DAY);
                    if (date.isBefore(cutoff)) fileStore.deleteIfExists(file);
                } catch (Exception ignored) {
                    // 非日志文件名的条目跳过
                }
            }
        } catch (Exception ignored) {
            // best-effort：日志清理失败不影响主流程
        }
    }

    private Path dir() {
        String raw = logsDir == null || logsDir.isBlank() ? "data/logs" : logsDir;
        return Path.of(raw).toAbsolutePath().normalize();
    }
}
