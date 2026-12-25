package com.wanxiang.engine.handbook;

import org.springframework.core.io.ClassPathResource;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 解析 handbook 文件夹里的文本文件：以 "## " 分节，节内用 key: value 行保存元数据。
 * 支持重复 key（limit_zh / consequence_zh 等）按行追加；未知 key 直接报错防止拼写漂移。
 */
final class HandbookTextParser {

    private HandbookTextParser() {}

    record Section(String name, Map<String, List<String>> fields) {
        String first(String key) {
            List<String> values = fields.get(key);
            return values == null || values.isEmpty() ? "" : values.get(0);
        }

        boolean has(String key) {
            return fields.containsKey(key);
        }

        List<String> all(String key) {
            List<String> values = fields.get(key);
            return values == null ? List.of() : values;
        }
    }

    static List<Section> read(String resourcePath, List<String> allowedKeys) {
        ClassPathResource resource = new ClassPathResource(resourcePath);
        if (!resource.exists()) {
            throw new IllegalStateException("Missing handbook text resource: " + resourcePath);
        }
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8))) {
            return parse(reader, resourcePath, allowedKeys);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to read handbook text resource " + resourcePath + ": " + e.getMessage(), e);
        }
    }

    static List<Section> parse(BufferedReader reader, String source, List<String> allowedKeys) throws Exception {
        List<Section> sections = new ArrayList<>();
        String currentName = null;
        Map<String, List<String>> currentFields = null;
        String line;
        int lineNo = 0;
        while ((line = reader.readLine()) != null) {
            lineNo++;
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            if (trimmed.startsWith("# ")) continue;
            if (trimmed.startsWith("## ")) {
                if (currentName != null) sections.add(new Section(currentName, currentFields));
                currentName = trimmed.substring(3).trim();
                if (currentName.isEmpty()) {
                    throw new IllegalStateException(source + ":" + lineNo + " has an empty section heading");
                }
                for (Section existing : sections) {
                    if (existing.name().equals(currentName)) {
                        throw new IllegalStateException(source + ":" + lineNo + " duplicates section: " + currentName);
                    }
                }
                currentFields = new LinkedHashMap<>();
                continue;
            }
            if (currentName == null) {
                throw new IllegalStateException(source + ":" + lineNo + " has content before the first '## section' heading");
            }
            int colon = trimmed.indexOf(':');
            if (colon <= 0) {
                throw new IllegalStateException(source + ":" + lineNo + " expected 'key: value' but got: " + trimmed);
            }
            String key = trimmed.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = trimmed.substring(colon + 1).trim();
            if (!allowedKeys.contains(key)) {
                throw new IllegalStateException(source + ":" + lineNo + " has unknown metadata key: " + key
                        + " (allowed: " + String.join(", ", allowedKeys) + ")");
            }
            currentFields.computeIfAbsent(key, k -> new ArrayList<>()).add(value);
        }
        if (currentName != null) sections.add(new Section(currentName, currentFields));
        return sections;
    }
}
