package com.wanxiang.engine.service.state;

import com.wanxiang.engine.domain.content.Template;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Template.data 只读访问：收口路人模板标记、默认标记与标签列表。 */
public final class TemplateData {

    private final Template template;

    private TemplateData(Template template) {
        if (template == null) throw new IllegalArgumentException("Template is required");
        this.template = template;
    }

    public static TemplateData of(Template template) {
        return new TemplateData(template);
    }

    public boolean transientBase() {
        return bool(raw().get("transientBase"));
    }

    public boolean defaultTemplate() {
        return bool(raw().get("default"));
    }

    public String description() {
        Object desc = raw().get("description");
        if (desc == null) desc = raw().get("summary");
        return desc == null ? "" : String.valueOf(desc).trim();
    }

    /** 模板标签支持 tags 数组或逗号分隔字符串（兼容 matchKeywords 字段名）。 */
    public List<String> tags() {
        Object raw = raw().get("tags");
        if (raw == null) raw = raw().get("matchKeywords");
        Set<String> out = new LinkedHashSet<>();
        if (raw instanceof List<?> list) {
            for (Object o : list) {
                if (o != null && !String.valueOf(o).isBlank()) out.add(String.valueOf(o).trim());
            }
        } else if (raw != null) {
            for (String s : String.valueOf(raw).split("[,，、;；]+")) {
                if (!s.isBlank()) out.add(s.trim());
            }
        }
        return new ArrayList<>(out);
    }

    private Map<String, Object> raw() {
        Map<String, Object> data = template.getData();
        return data == null ? Map.of() : data;
    }

    private static boolean bool(Object v) {
        return Boolean.TRUE.equals(v) || "true".equalsIgnoreCase(String.valueOf(v));
    }
}
