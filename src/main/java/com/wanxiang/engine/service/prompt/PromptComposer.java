package com.wanxiang.engine.service.prompt;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * XML 提示词配置组合器：
 * - prompts/<role>.xml：<prompt id="role"><locale code="zh-CN|en">...</locale></prompt>
 * - prompts/shared/fragments.xml：按语言存放共享片段 <fragment id="..."><locale ...>
 * - prompts/editor.xml + editor_agent.xml：编辑器 Agent 分片提示词
 * - 模板与片段中可用 {{include:fragmentId}}（按当前语言解析）或 {{include:editor/partId}} 引用分片；
 *   旧式 {{include:path.txt}} 仍支持（用于测试/兼容直接拼装）。
 * 所有 XML 读取统一委托 PromptXmlConfigs（Jackson XML），本类只负责模板 include 展开。
 */
public final class PromptComposer {

    private static final Pattern INCLUDE = Pattern.compile("\\{\\{include:([^}]+)}}");
    private static final int MAX_DEPTH = 12;
    private static final String DEFAULT_LOCALE = "zh-CN";
    private static final Map<String, String> LEGACY_CACHE = new ConcurrentHashMap<>();

    private PromptComposer() {}

    // ================= public API =================

    /** 读取并组合 classpath 提示词；支持 prompts/<role>.xml、prompts/en/<role>.txt（映射到 XML）与旧式 .txt include */
    public static String composeResource(String resourcePath) {
        String path = resourcePath == null ? "" : resourcePath.trim().replace('\\', '/');
        String locale = DEFAULT_LOCALE;
        String id = null;
        if (path.startsWith("prompts/en/") && path.endsWith(".txt")) {
            locale = "en";
            id = path.substring("prompts/en/".length(), path.length() - 4);
        } else if (path.startsWith("prompts/") && path.endsWith(".txt") && !path.substring("prompts/".length()).contains("/")) {
            id = path.substring("prompts/".length(), path.length() - 4);
            if ("editor_agent".equals(id)) locale = "en";
        } else if (path.startsWith("prompts/") && path.endsWith(".xml") && !path.substring("prompts/".length()).contains("/")) {
            id = path.substring("prompts/".length(), path.length() - 4);
            if ("editor_agent".equals(id)) locale = "en";
        }
        if (id != null && new org.springframework.core.io.ClassPathResource("prompts/" + id + ".xml").exists()) {
            return composePrompt(id, locale);
        }
        // 兼容：旧式文本资源（例如测试用 cycle 文件）或已有路径
        String raw = readLegacy(path);
        return composeTemplate(raw, locale, new LinkedHashSet<>(), 0);
    }

    /** 读取某个提示词 XML 的指定语言版本并解析 {{include:...}} */
    public static String composePrompt(String promptId, String locale) {
        String lang = normalizeLocale(locale);
        Map<String, String> locales = PromptXmlConfigs.promptLocales(promptId);
        String template = locales.get(lang);
        if (template == null && !DEFAULT_LOCALE.equals(lang)) template = locales.get(DEFAULT_LOCALE);
        if (template == null) throw new IllegalStateException("Prompt locale not found: " + promptId + " [" + locale + "]");
        return composeTemplate(template, lang, new LinkedHashSet<>(), 0);
    }

    /** 兼容旧测试/直接拼装：解析一段模板中的 include */
    public static String compose(String raw, String source) {
        return composeTemplate(raw == null ? "" : raw, DEFAULT_LOCALE, new LinkedHashSet<>(), 0);
    }

    public static String resolveFragment(String id, String locale) {
        String lang = normalizeLocale(locale);
        Map<String, String> map = PromptXmlConfigs.fragments().get(id);
        if (map == null) return null;
        String v = map.get(lang);
        if (v == null) v = map.get(DEFAULT_LOCALE);
        return v;
    }

    // ================= include resolution =================

    private static String composeTemplate(String raw, String locale, Set<String> stack, int depth) {
        if (depth > MAX_DEPTH) throw new IllegalStateException("Prompt include depth exceeded");
        String source = "depth:" + depth;
        if (!stack.add(source)) throw new IllegalStateException("Prompt include cycle detected");
        Matcher m = INCLUDE.matcher(raw);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String ref = m.group(1) == null ? "" : m.group(1).trim();
            String child;
            if (ref.startsWith("editor/")) {
                String partId = ref.substring("editor/".length());
                Map<String, String> parts = PromptXmlConfigs.editorParts();
                String rawPart = parts.get(partId);
                if (rawPart == null) throw new IllegalStateException("Editor prompt part not found: " + partId);
                child = composeTemplate(rawPart, locale, stack, depth + 1);
            } else if (!ref.contains("/") && !ref.endsWith(".txt")) {
                String frag = resolveFragment(ref, locale);
                if (frag != null) {
                    child = composeTemplate(frag, locale, stack, depth + 1);
                } else {
                    // 未知片段：按旧式路径再试一次
                    validateRelativePath(ref);
                    child = composeTemplate(readLegacy("prompts/" + ref), locale, stack, depth + 1);
                }
            } else {
                validateRelativePath(ref);
                child = composeTemplate(readLegacy("prompts/" + ref), locale, stack, depth + 1);
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(child.stripTrailing()));
        }
        m.appendTail(sb);
        stack.remove(source);
        return sb.toString();
    }

    private static void validateRelativePath(String path) {
        if (path.isBlank() || path.startsWith("/") || path.contains("..") || path.contains("\\")) {
            throw new IllegalArgumentException("Invalid prompt include path: " + path);
        }
    }

    private static String normalizeLocale(String locale) {
        if (locale == null) return DEFAULT_LOCALE;
        String l = locale.trim();
        if (l.equalsIgnoreCase("en") || l.toLowerCase().startsWith("en-")) return "en";
        if (l.equalsIgnoreCase("zh") || l.toLowerCase().startsWith("zh-")) return "zh-CN";
        return l;
    }

    private static String readLegacy(String resourcePath) {
        validateRelativePath(resourcePath.startsWith("prompts/") ? resourcePath.substring("prompts/".length()) : resourcePath);
        return LEGACY_CACHE.computeIfAbsent(resourcePath, key -> {
            try (java.io.InputStream in = new org.springframework.core.io.ClassPathResource(key).getInputStream()) {
                return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            } catch (Exception e) {
                throw new IllegalStateException("Prompt resource not found: " + key, e);
            }
        });
    }
}
