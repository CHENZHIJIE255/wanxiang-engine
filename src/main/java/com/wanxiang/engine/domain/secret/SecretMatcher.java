package com.wanxiang.engine.domain.secret;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 秘密文本匹配的统一领域策略（纯函数，无 Spring/Jackson/持久化依赖）：
 * - keywords / 秘密原文匹配；
 * - NFKC + 只保留字母数字的归一化（防空格、标点、全角、零宽字符拆字绕过）；
 * - 拆字变体清理。
 * 所有秘密检测、硬校验、文本清理都从这里取规则，避免多份实现漂移。
 */
public final class SecretMatcher {

    private SecretMatcher() {}

    public static List<String> keywordsOf(Map<String, Object> secret) {
        List<String> out = new ArrayList<>();
        Object kw = secret == null ? null : secret.get("keywords");
        if (kw instanceof List<?> l) {
            for (Object o : l) {
                if (o != null && !String.valueOf(o).isBlank()) out.add(String.valueOf(o).trim());
            }
        }
        return out;
    }

    public static String secretTextOf(Map<String, Object> secret) {
        Object v = secret == null ? null : secret.get("text");
        return v == null ? "" : String.valueOf(v).trim();
    }

    /** 归一化用于泄密匹配：NFKC 全角转半角、只保留字母/数字（中文算字母）、转小写 */
    public static String normalize(String text) {
        if (text == null || text.isEmpty()) return "";
        String nfkc = Normalizer.normalize(text, Normalizer.Form.NFKC);
        StringBuilder sb = new StringBuilder(nfkc.length());
        for (int i = 0; i < nfkc.length(); ) {
            int cp = nfkc.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isLetterOrDigit(cp)) sb.appendCodePoint(Character.toLowerCase(cp));
        }
        return sb.toString();
    }

    /** term 是否出现在 text 中：先原文匹配，再用归一化文本匹配（捕获拆字/插入标点/全角） */
    public static boolean containsTerm(String text, String normalizedText, String term) {
        if (term == null) return false;
        String t = term.trim();
        if (t.isEmpty()) return false;
        if (text != null && text.contains(t)) return true;
        if (t.length() < 2) return false;
        String nt = normalize(t);
        if (nt.length() < 2 || normalizedText == null) return false;
        return normalizedText.contains(nt);
    }

    /** 在一段文本中匹配某条秘密：返回命中的关键词或 "原文"；未命中返回 null */
    public static String findHit(String text, List<String> keywords, String secretText) {
        if (text == null || text.isBlank()) return null;
        String norm = normalize(text);
        for (String kw : keywords) {
            if (kw != null && kw.length() >= 2 && containsTerm(text, norm, kw)) return kw;
        }
        if (secretText != null && secretText.length() >= 8 && containsTerm(text, norm, secretText)) return "原文";
        return null;
    }

    public static String findHit(String text, Map<String, Object> secret) {
        return findHit(text, keywordsOf(secret), secretTextOf(secret));
    }

    /** 文本中命中的全部 secretId（按传入顺序去重） */
    public static Set<String> matchedSecretIds(String text, List<Map<String, Object>> secrets) {
        Set<String> out = new LinkedHashSet<>();
        if (text == null || text.isBlank() || secrets == null) return out;
        String norm = normalize(text);
        for (Map<String, Object> secret : secrets) {
            if (secret == null) continue;
            String sid = secret.get("id") == null ? "" : String.valueOf(secret.get("id"));
            if (sid.isBlank()) continue;
            boolean hit = false;
            for (String kw : keywordsOf(secret)) {
                if (kw.length() >= 2 && containsTerm(text, norm, kw)) { hit = true; break; }
            }
            if (!hit) {
                String stext = secretTextOf(secret);
                if (stext.length() >= 8 && containsTerm(text, norm, stext)) hit = true;
            }
            if (hit) out.add(sid);
        }
        return out;
    }

    /** 清除/替换 term 的原文与“字符间夹空白/标点/符号”变体；过长文本只做原文替换避免正则过大 */
    public static String replaceTermVariants(String text, String term, String replacement) {
        if (text == null || term == null || term.isBlank()) return text;
        String rep = replacement == null ? "" : replacement;
        String out = text.replace(term, rep);
        if (term.length() < 2 || term.length() > 16) return out;
        StringBuilder regex = new StringBuilder();
        int i = 0;
        while (i < term.length()) {
            int cp = term.codePointAt(i);
            i += Character.charCount(cp);
            if (regex.length() > 0) regex.append("[\\s\\p{Punct}\\p{S}]*");
            regex.append(Pattern.quote(new String(Character.toChars(cp))));
        }
        try {
            Pattern p = Pattern.compile(regex.toString(), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            Matcher m = p.matcher(out);
            if (m.find()) out = m.replaceAll(Matcher.quoteReplacement(rep));
        } catch (Exception ignored) {
            // 非法/超长正则变体回退为仅原文替换
        }
        return out;
    }
}
