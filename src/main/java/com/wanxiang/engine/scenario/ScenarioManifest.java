package com.wanxiang.engine.scenario;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** scenario.json 的类型化 JavaBean 模型 */
@Data
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ScenarioManifest extends Extensible {
    private Integer schemaVersion = 1;
    private String language = "zh-CN";
    private String scenarioId;
    private String name;
    private String version;
    private String description;
    private Map<String, Object> rules = new LinkedHashMap<>();
    private Entry entry = new Entry();
    private String playerId;
    private String startArc;
    private List<String> party = new ArrayList<>();
    private Map<String, String> promptExtras = new LinkedHashMap<>();

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Entry extends Extensible {
        private int day = 1;
        private int hour = 8;
        private int minute = 0;
        private String location;
    }
}
