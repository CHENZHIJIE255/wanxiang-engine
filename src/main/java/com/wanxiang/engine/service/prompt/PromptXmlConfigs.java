package com.wanxiang.engine.service.prompt;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlElementWrapper;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlRootElement;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlText;

import javax.xml.stream.XMLInputFactory;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 统一的 XML 配置加载器（基于开源 Jackson XML / jackson-dataformat-xml，Apache-2.0）。
 * 负责读取 prompts 下的提示词、共享片段、编辑器分片以及 labels.xml，避免各服务各自手写 DOM/SAX 解析。
 * XML 使用 StAX（Woodstox）解析，显式关闭 DTD 与外部实体。
 */
public final class PromptXmlConfigs {

    private static final XmlMapper XML = createMapper();
    private static final Map<String, Map<String, String>> PROMPTS = new ConcurrentHashMap<>();
    private static volatile Map<String, Map<String, String>> fragments;
    private static volatile Map<String, String> editorParts;
    private static volatile Map<String, String> labels;

    private PromptXmlConfigs() {}

    private static XmlMapper createMapper() {
        try {
            XMLInputFactory in = XMLInputFactory.newFactory();
            in.setProperty(XMLInputFactory.SUPPORT_DTD, false);
            in.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
            in.setProperty(XMLInputFactory.IS_REPLACING_ENTITY_REFERENCES, false);
            com.fasterxml.jackson.dataformat.xml.XmlFactory factory =
                    new com.fasterxml.jackson.dataformat.xml.XmlFactory(in, null);
            return new XmlMapper(factory);
        } catch (Exception e) {
            // 配置失败时退回默认 XmlMapper（Woodstox 默认同样不展开外部实体）
            return new XmlMapper();
        }
    }

    public static Map<String, String> promptLocales(String promptId) {
        if (promptId == null || promptId.isBlank() || promptId.contains("/") || promptId.contains("..")) {
            throw new IllegalArgumentException("Invalid prompt id: " + promptId);
        }
        return PROMPTS.computeIfAbsent(promptId, id -> {
            PromptDoc doc = read("prompts/" + id + ".xml", PromptDoc.class);
            Map<String, String> map = new LinkedHashMap<>();
            if (doc.locales != null) {
                for (LocaleBlock b : doc.locales) {
                    if (b == null || b.code == null || b.code.isBlank()) continue;
                    map.put(b.code, b.text == null ? "" : b.text);
                }
            }
            return Collections.unmodifiableMap(map);
        });
    }

    public static Map<String, Map<String, String>> fragments() {
        Map<String, Map<String, String>> out = fragments;
        if (out != null) return out;
        synchronized (PromptXmlConfigs.class) {
            if (fragments != null) return fragments;
            FragmentsDoc doc = read("prompts/shared/fragments.xml", FragmentsDoc.class);
            Map<String, Map<String, String>> map = new LinkedHashMap<>();
            if (doc.fragments != null) {
                for (Fragment f : doc.fragments) {
                    if (f == null || f.id == null || f.id.isBlank()) continue;
                    Map<String, String> locales = new LinkedHashMap<>();
                    if (f.locales != null) {
                        for (LocaleBlock b : f.locales) {
                            if (b == null || b.code == null || b.code.isBlank()) continue;
                            locales.put(b.code, b.text == null ? "" : b.text);
                        }
                    }
                    map.put(f.id, Collections.unmodifiableMap(locales));
                }
            }
            fragments = Collections.unmodifiableMap(map);
            return fragments;
        }
    }

    public static Map<String, String> editorParts() {
        Map<String, String> out = editorParts;
        if (out != null) return out;
        synchronized (PromptXmlConfigs.class) {
            if (editorParts != null) return editorParts;
            EditorDoc doc = read("prompts/editor.xml", EditorDoc.class);
            Map<String, String> map = new LinkedHashMap<>();
            if (doc.parts != null && doc.parts.parts != null) {
                for (Part p : doc.parts.parts) {
                    if (p != null && p.id != null && !p.id.isBlank()) map.put(p.id, p.text == null ? "" : p.text);
                }
            }
            editorParts = Collections.unmodifiableMap(map);
            return editorParts;
        }
    }

    public static Map<String, String> labels() {
        Map<String, String> out = labels;
        if (out != null) return out;
        synchronized (PromptXmlConfigs.class) {
            if (labels != null) return labels;
            LabelsDoc doc = read("prompts/labels.xml", LabelsDoc.class);
            Map<String, String> map = new LinkedHashMap<>();
            if (doc.groups != null) {
                for (LabelGroup g : doc.groups) {
                    if (g == null || g.texts == null) continue;
                    for (LabelText t : g.texts) {
                        if (t != null && t.id != null && !t.id.isBlank()) map.put(t.id, t.text == null ? "" : t.text);
                    }
                }
            }
            labels = Collections.unmodifiableMap(map);
            return labels;
        }
    }

    private static <T> T read(String resourcePath, Class<T> type) {
        try (InputStream in = new org.springframework.core.io.ClassPathResource(resourcePath).getInputStream()) {
            byte[] bytes = in.readAllBytes();
            return XML.readValue(new ByteArrayInputStream(bytes), type);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load XML config (" + resourcePath + "): " + e.getMessage(), e);
        }
    }

    // ================= Jackson XML DTO =================

    @JsonIgnoreProperties(ignoreUnknown = true)
    @JacksonXmlRootElement(localName = "prompt")
    public static class PromptDoc {
        @JacksonXmlProperty(isAttribute = true)
        public String id;
        @JacksonXmlElementWrapper(useWrapping = false)
        @JacksonXmlProperty(localName = "locale")
        public List<LocaleBlock> locales = new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class LocaleBlock {
        @JacksonXmlProperty(isAttribute = true)
        public String code;
        @JacksonXmlText
        public String text;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    @JacksonXmlRootElement(localName = "fragments")
    public static class FragmentsDoc {
        @JacksonXmlElementWrapper(useWrapping = false)
        @JacksonXmlProperty(localName = "fragment")
        public List<Fragment> fragments = new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Fragment {
        @JacksonXmlProperty(isAttribute = true)
        public String id;
        @JacksonXmlElementWrapper(useWrapping = false)
        @JacksonXmlProperty(localName = "locale")
        public List<LocaleBlock> locales = new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    @JacksonXmlRootElement(localName = "editor")
    public static class EditorDoc {
        public EditorParts parts;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class EditorParts {
        @JacksonXmlElementWrapper(useWrapping = false)
        @JacksonXmlProperty(localName = "part")
        public List<Part> parts = new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Part {
        @JacksonXmlProperty(isAttribute = true)
        public String id;
        @JacksonXmlText
        public String text;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    @JacksonXmlRootElement(localName = "labels")
    public static class LabelsDoc {
        @JacksonXmlElementWrapper(useWrapping = false)
        @JacksonXmlProperty(localName = "group")
        public List<LabelGroup> groups = new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class LabelGroup {
        @JacksonXmlProperty(isAttribute = true)
        public String name;
        @JacksonXmlElementWrapper(useWrapping = false)
        @JacksonXmlProperty(localName = "text")
        public List<LabelText> texts = new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class LabelText {
        @JacksonXmlProperty(isAttribute = true)
        public String id;
        @JacksonXmlText
        public String text;
    }
}
