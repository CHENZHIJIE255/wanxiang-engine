package com.wanxiang.engine.service.context;

import com.wanxiang.engine.ai.TokenCounter;
import com.wanxiang.engine.service.prompt.PromptLabels;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * GM 各层上下文 token 预算守卫：
 * - 只裁剪 user 上下文，不改 system 规则/输出 schema；
 * - 超预算时优先反复缩短最长的【...】上下文段（保留段首与段尾），直到满足预算；
 * - 预算为 0 表示关闭限制。
 */
@Slf4j
@Service
public class ContextBudgetService {

    public String fit(String stage, String systemPrompt, String userPrompt, int maxTokens) {
        if (maxTokens <= 0 || userPrompt == null || userPrompt.isEmpty()) return userPrompt;
        String sys = systemPrompt == null ? "" : systemPrompt;
        int total = TokenCounter.count(sys + "\n" + userPrompt);
        if (total <= maxTokens) return userPrompt;
        int sysTokens = TokenCounter.count(sys);
        if (sysTokens >= maxTokens - 20) {
            log.warn("上下文预算过低，system 已接近上限（{}）：{} tokens / 上限 {}", stage, sysTokens, maxTokens);
            return userPrompt;
        }
        String trimmed = trimLongestSections(userPrompt, maxTokens - sysTokens);
        int after = TokenCounter.count(sys + "\n" + trimmed);
        log.info("上下文超预算（{}）：{} -> {} tokens（上限 {}）", stage, total, after, maxTokens);
        return trimmed;
    }

    private String trimLongestSections(String user, int targetUserTokens) {
        List<String> sections = new ArrayList<>(Arrays.asList(user.split("(?m)(?=^【)", -1)));
        String marker = PromptLabels.get("turn_pipeline.068");
        if (marker == null || marker.isBlank()) marker = "\n...\n";
        for (int round = 0; round < 40; round++) {
            if (TokenCounter.count(String.join("", sections)) <= targetUserTokens) break;
            int longest = -1;
            int longestLen = 0;
            for (int i = 0; i < sections.size(); i++) {
                int len = sections.get(i) == null ? 0 : sections.get(i).length();
                if (len > longestLen) { longestLen = len; longest = i; }
            }
            if (longest < 0 || longestLen <= 180) break;
            String s = sections.get(longest);
            int headLen = Math.max(120, (int) Math.round(s.length() * 0.55));
            int tailLen = Math.max(40, (int) Math.round(s.length() * 0.2));
            if (headLen + tailLen + marker.length() >= s.length()) {
                headLen = Math.max(0, s.length() * 2 / 3);
                tailLen = Math.max(0, s.length() / 6);
            }
            String cut = s.substring(0, Math.min(headLen, s.length()))
                    + marker
                    + (tailLen > 0 ? s.substring(Math.max(0, s.length() - tailLen)) : "");
            sections.set(longest, cut);
        }
        String out = String.join("", sections);
        if (TokenCounter.count(out) > targetUserTokens && out.length() > 200) {
            int keep = Math.max(120, out.length() * targetUserTokens / Math.max(1, TokenCounter.count(out)) * 9 / 10);
            int head = Math.max(80, keep * 2 / 3);
            int tail = Math.max(40, keep - head);
            if (head + tail < out.length()) {
                out = out.substring(0, head) + marker + out.substring(out.length() - tail);
            }
        }
        return out;
    }
}
