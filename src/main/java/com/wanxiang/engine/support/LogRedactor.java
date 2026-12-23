package com.wanxiang.engine.support;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 日志/错误文本脱敏：API Key、Authorization/Bearer、URL 凭据、常见密钥格式以及敏感字段名。
 * 所有日志写入、错误返回、Prompt 审计前都必须经过这里，AI Key 永远不允许落入任何日志文件。
 */
public final class LogRedactor {

    public static final String MASK = "***";

    private static final Set<String> SENSITIVE_KEYS = Set.of(
            "apikey", "xapikey", "authorization", "bearer", "token", "accesstoken",
            "refreshtoken", "secret", "secretkey", "clientsecret", "password", "passwd", "credential", "credentials");

    private static final Pattern BEARER = Pattern.compile("(?i)(bearer\\s+)([A-Za-z0-9._~+/=-]{4,})");
    private static final Pattern AUTH_HEADER = Pattern.compile("(?i)(authorization\\s*[:=]\\s*)(?!bearer\\b)[^\\s,;\"'}]+");
    private static final Pattern KEY_VALUE = Pattern.compile(
            "(?i)((?:api[_-]?key|x-api-key|access[_-]?token|refresh[_-]?token|secret[_-]?key|auth[_-]?token"
                    + "|token|auth|password|passwd|secret)\\s*[\"']?\\s*[:=]\\s*[\"']?)([^\"'\\s,;&}\\]]+)");
    private static final Pattern PREFIXED_KEY = Pattern.compile(
            "\\b(?:sk|rk|pk|gsk|xai|hf|ghp|github_pat|glpat|AIza)[-_A-Za-z0-9]{6,}\\b");
    private static final Pattern URL_USERINFO = Pattern.compile("(https?://)([^/@\\s]+)@");
    private static final Pattern URL_QUERY_SECRET = Pattern.compile(
            "(?i)([?&](?:api[_-]?key|key|token|access_token|auth|secret)=)[^&#\\s]+");

    private LogRedactor() {}

    public static String redact(String text) {
        return redact(text, null);
    }

    /** 去掉文本中的常见密钥格式，并替换当前配置的精确 API Key（如果提供）。 */
    public static String redact(String text, String exactSecret) {
        if (text == null || text.isEmpty()) return text;
        String out = text;
        if (exactSecret != null && !exactSecret.isBlank() && exactSecret.length() >= 4) {
            out = out.replace(exactSecret.trim(), MASK);
        }
        out = BEARER.matcher(out).replaceAll("$1" + MASK);
        out = AUTH_HEADER.matcher(out).replaceAll("$1" + MASK);
        out = KEY_VALUE.matcher(out).replaceAll("$1" + MASK);
        out = PREFIXED_KEY.matcher(out).replaceAll(MASK);
        out = URL_USERINFO.matcher(out).replaceAll("$1" + MASK + "@");
        out = URL_QUERY_SECRET.matcher(out).replaceAll("$1" + MASK);
        return out;
    }

    /** 日志上下文的递归脱敏：敏感字段名整值替换，其余字符串做模式 + 精确 Key 脱敏。 */
    public static Object redactValue(Object value) {
        return redactValue(value, null);
    }

    public static Object redactValue(Object value, String exactSecret) {
        if (value == null) return null;
        if (value instanceof CharSequence s) return redact(s.toString(), exactSecret);
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : map.entrySet()) {
                String key = String.valueOf(e.getKey());
                Object v = e.getValue();
                if (isSensitiveKey(key)) {
                    out.put(key, v == null || String.valueOf(v).isBlank() ? v : MASK);
                } else {
                    out.put(key, redactValue(v, exactSecret));
                }
            }
            return out;
        }
        if (value instanceof Iterable<?> it) {
            List<Object> out = new ArrayList<>();
            for (Object o : it) out.add(redactValue(o, exactSecret));
            return out;
        }
        if (value instanceof Object[] arr) {
            List<Object> out = new ArrayList<>(arr.length);
            for (Object o : arr) out.add(redactValue(o, exactSecret));
            return out;
        }
        return value;
    }

    private static boolean isSensitiveKey(String key) {
        if (key == null) return false;
        String normalized = key.trim().toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
        return SENSITIVE_KEYS.contains(normalized);
    }
}
