package com.wanxiang.engine.i18n;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;

import java.io.InputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 后端资源文案加载器：按领域/语言读取 classpath:i18n/&lt;domain&gt;/&lt;locale&gt;.json。
 * 当前支持 zh-CN / en；格式使用 {{name}} 占位符，缺失 key/占位符时显式失败，避免静默漏翻。
 */
public final class ResourceMessages {

    private static final String DEFAULT_LOCALE = "zh-CN";
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{([A-Za-z0-9_]+)}}");
    private static final ObjectMapper OM = new ObjectMapper();
    private static final Map<String, Map<String, String>> CACHE = new ConcurrentHashMap<>();

    private ResourceMessages() {}

    public static String get(String domain, String locale, String key) {
        String v = all(domain, locale).get(key);
        if (v == null) {
            throw new IllegalStateException("Missing i18n key: " + domain + "/" + normalizeLocale(locale) + " [" + key + "]");
        }
        return v;
    }

    public static String format(String domain, String locale, String key, Map<String, ?> vars) {
        String template = get(domain, locale, key);
        Matcher m = PLACEHOLDER.matcher(template);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String name = m.group(1);
            if (vars == null || !vars.containsKey(name)) {
                throw new IllegalArgumentException("Missing i18n placeholder: " + name + " in " + domain + "/" + key);
            }
            Object value = vars.get(name);
            m.appendReplacement(sb, Matcher.quoteReplacement(value == null ? "" : String.valueOf(value)));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    public static Map<String, String> all(String domain, String locale) {
        if (domain == null || !domain.matches("^[A-Za-z0-9_-]+$")) {
            throw new IllegalArgumentException("Invalid i18n domain: " + domain);
        }
        String lang = normalizeLocale(locale);
        return CACHE.computeIfAbsent(domain + "/" + lang, ignored -> load(domain, lang));
    }

    public static Set<String> keys(String domain, String locale) {
        return all(domain, locale).keySet();
    }

    public static String normalizeLocale(String locale) {
        if (locale == null) return DEFAULT_LOCALE;
        String l = locale.trim().toLowerCase(Locale.ROOT);
        if (l.equals("en") || l.startsWith("en-")) return "en";
        return DEFAULT_LOCALE;
    }

    private static Map<String, String> load(String domain, String locale) {
        String path = "i18n/" + domain + "/" + locale + ".json";
        ClassPathResource res = new ClassPathResource(path);
        if (!res.exists()) throw new IllegalStateException("Missing i18n resource: " + path);
        try (InputStream in = res.getInputStream()) {
            Map<String, String> raw = OM.readValue(in, new TypeReference<LinkedHashMap<String, String>>() {});
            if (raw == null) throw new IllegalStateException("Empty i18n resource: " + path);
            Map<String, String> out = new LinkedHashMap<>();
            for (Map.Entry<String, String> e : raw.entrySet()) {
                if (e.getKey() == null || e.getKey().isBlank()) {
                    throw new IllegalStateException("Blank i18n key in " + path);
                }
                if (e.getValue() == null) {
                    throw new IllegalStateException("Null i18n value for " + e.getKey() + " in " + path);
                }
                out.put(e.getKey(), e.getValue());
            }
            return Collections.unmodifiableMap(out);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load i18n resource (" + path + "): " + e.getMessage(), e);
        }
    }
}
