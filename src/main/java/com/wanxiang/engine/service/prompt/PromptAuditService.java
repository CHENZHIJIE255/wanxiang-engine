package com.wanxiang.engine.service.prompt;

import com.wanxiang.engine.ai.LlmRuntimeConfig;
import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import com.wanxiang.engine.support.LogRedactor;
import com.wanxiang.engine.service.state.SaveStateData;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 本地 prompt 审计：按回合把实际发给模型的 system / user 文本与模型响应写入
 * data/audit/prompts/turn-XXXX.txt（受控本地文件，不对外暴露，不随剧本导出）。
 * 生成前硬拦截的候选 prompt 也会以 status=BLOCKED 记录，但不会发给模型。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PromptAuditService {

    private final ScenarioRuntimePaths runtimePaths;

    @Value("${wanxiang.audit.prompts.enabled:true}")
    private boolean enabled;

    @Autowired(required = false)
    private LlmRuntimeConfig runtimeConfig;

    private final AtomicInteger seq = new AtomicInteger();
    private final Object lock = new Object();

    public void record(SaveState st, int turnNo, String stage, String systemPrompt, String userPrompt,
                       String response, Long durationMs, String error) {
        String status = error == null ? "OK" : "ERROR";
        append(st, turnNo, stage, status, systemPrompt, userPrompt, response, durationMs, error);
    }

    public void recordBlocked(SaveState st, String stage, String systemPrompt, String userPrompt, String reason) {
        int turnNo = st == null ? 0 : SaveStateData.of(st).turnNo() + 1;
        append(st, turnNo, stage, "BLOCKED", systemPrompt, userPrompt,
                "（未发送给模型：生成前硬拦截：" + (reason == null ? "" : reason) + "）", 0L, null);
    }

    private void append(SaveState st, int turnNo, String stage, String status, String systemPrompt, String userPrompt,
                        String response, Long durationMs, String error) {
        if (!enabled) return;
        try {
            synchronized (lock) {
                Path dir = runtimePaths.auditDir().resolve("prompts");
                Files.createDirectories(dir);
                int n = turnNo > 0 ? turnNo : (st == null ? 0 : SaveStateData.of(st).turnNo() + 1);
                Path file = dir.resolve(String.format("turn-%04d.txt", n));
                String apiKey = currentApiKey();
                String sys = LogRedactor.redact(systemPrompt == null ? "" : systemPrompt, apiKey);
                String usr = LogRedactor.redact(userPrompt == null ? "" : userPrompt, apiKey);
                String resp = LogRedactor.redact(response == null ? "" : response, apiKey);
                String safeError = error == null ? null : LogRedactor.redact(error, apiKey);
                StringBuilder sb = new StringBuilder();
                sb.append("\n================================================================================\n");
                sb.append("# seq=").append(seq.incrementAndGet())
                  .append(" turn=").append(n)
                  .append(" stage=").append(stage == null ? "" : stage)
                  .append(" status=").append(status);
                if (st != null) {
                    sb.append(" gameTime=第").append(st.getDay()).append("天 ")
                      .append(String.format("%02d:%02d", st.getHour(), st.getMinute()));
                }
                sb.append(" loggedAt=").append(LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
                if (durationMs != null) sb.append(" durationMs=").append(durationMs);
                sb.append("\n");
                sb.append("chars: system=").append(sys.length())
                  .append(" user=").append(usr.length())
                  .append(" response=").append(resp.length()).append("\n");
                sb.append("--- SYSTEM ---\n").append(sys).append("\n");
                sb.append("--- USER ---\n").append(usr).append("\n");
                sb.append("--- RESPONSE ---\n").append(resp).append("\n");
                if (safeError != null && !safeError.isBlank()) sb.append("--- ERROR ---\n").append(safeError).append("\n");
                Files.writeString(file, sb.toString(), StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            }
        } catch (Exception e) {
            log.warn("写 prompt 审计文件失败：{}", LogRedactor.redact(e.getMessage(), currentApiKey()));
        }
    }

    private String currentApiKey() {
        try {
            if (runtimeConfig == null) return null;
            LlmRuntimeConfig.Settings s = runtimeConfig.current();
            return s == null ? null : s.getApiKey();
        } catch (Exception ignored) {
            return null;
        }
    }

    /** reset 时清理当前局的 prompt 审计文件 */
    public void reset() {
        synchronized (lock) {
            try {
                Path dir = runtimePaths.auditDir().resolve("prompts");
                if (Files.isDirectory(dir)) {
                    try (var walk = Files.walk(dir)) {
                        walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                            try { Files.deleteIfExists(p); } catch (Exception ignored) { }
                        });
                    }
                }
                seq.set(0);
            } catch (Exception e) {
                log.warn("清理 prompt 审计目录失败：{}", LogRedactor.redact(e.getMessage(), currentApiKey()));
            }
        }
    }
}
