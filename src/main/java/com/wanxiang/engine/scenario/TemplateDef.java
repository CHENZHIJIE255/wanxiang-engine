package com.wanxiang.engine.scenario;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** templates/*.json 的类型化 JavaBean 模型 */
@Data
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
@HandbookDoc("fields/template")
public class TemplateDef extends Extensible {
    @FieldRule(required = ValidationCode.TEMPLATE_MISSING_ID, idFormat = true)
    private String id;
    @FieldRule(required = ValidationCode.TEMPLATE_MISSING_NAME, maxLength = 64, maxLengthCode = ValidationCode.TEMPLATE_NAME_TOO_LONG)
    private String name;
    private TemplateData data = new TemplateData();

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @HandbookDoc("fields/template/data")
    public static class TemplateData extends Extensible {
        private boolean transientBase;
        @JsonProperty("default")
        private boolean defaultTemplate;
        private String description;
        private String summary;
        private List<String> tags = new ArrayList<>();
        private List<String> commonKnowledge = new ArrayList<>();
        private List<WorldviewDef> worldview = new ArrayList<>();
        private Map<String, Object> values = new LinkedHashMap<>();
        private List<String> constraints = new ArrayList<>();
        private String speech;
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @HandbookDoc("fields/template/worldview")
    public static class WorldviewDef extends Extensible {
        private String text;
        private Double certainty;
        private Boolean falsifiable;
    }
}
