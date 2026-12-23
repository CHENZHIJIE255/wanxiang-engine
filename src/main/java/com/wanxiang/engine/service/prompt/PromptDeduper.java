package com.wanxiang.engine.service.prompt;

import com.wanxiang.engine.service.LlmGateway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 提示词安全去重器：只做确定性“完全重复行”去重，不做语义合并。
 * 保留：空行、短行（<8 字符）、章节标题（【...】/#）、JSON/代码围栏内内容。
 * 作用范围：LlmGateway 发送前对 system / user 各自去重，避免剧本补充提示或拼装造成的重复行。
 */
@Component
public class PromptDeduper {

    private final boolean enabled;

    public PromptDeduper(@Value("${wanxiang.prompt.dedup.enabled:true}") boolean enabled) {
        this.enabled = enabled;
    }

    public String dedupe(String text) {
        if (!enabled || text == null || text.isBlank()) return text;
        String[] lines = text.split("\n", -1);
        List<String> kept = new ArrayList<>(lines.length);
        Set<String> seen = new HashSet<>();
        boolean inFence = false;
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("```")) {
                inFence = !inFence;
                kept.add(line);
                continue;
            }
            if (inFence || trimmed.isEmpty() || trimmed.length() < 8 || keepAlways(trimmed)) {
                kept.add(line);
                continue;
            }
            String key = trimmed.replaceAll("\\s+", " ");
            if (seen.add(key)) {
                kept.add(line);
            }
        }
        return String.join("\n", kept);
    }

    private boolean keepAlways(String trimmed) {
        if (trimmed.startsWith("【") && trimmed.endsWith("】")) return true;
        if (trimmed.startsWith("#")) return true;
        char c = trimmed.charAt(0);
        return c == '{' || c == '}' || c == '[' || c == ']' || c == '"' || c == '\'' || c == '`';
    }
}
