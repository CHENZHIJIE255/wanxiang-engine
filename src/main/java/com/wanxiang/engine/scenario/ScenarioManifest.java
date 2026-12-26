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

/** scenario.json 的类型化 JavaBean 模型 */
@Data
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
@HandbookDoc("fields/scenario")
public class ScenarioManifest extends Extensible {
    private Integer schemaVersion = 1;
    @FieldRule(allowedValues = {"zh-CN", "en"}, allowedValuesCode = ValidationCode.INVALID_LANGUAGE)
    private String language = "zh-CN";
    private String scenarioId;
    @FieldRule(required = ValidationCode.MISSING_NAME)
    private String name;
    private String version;
    private String description;
    @FieldRule(required = ValidationCode.MISSING_ENTRY_LOCATION)
    private Entry entry = new Entry();
    @FieldRule(required = ValidationCode.MISSING_PLAYER_ID)
    private String playerId;
    @FieldRule(required = ValidationCode.MISSING_START_ARC)
    private String startArc;
    private List<String> party = new ArrayList<>();
    private PromptExtrasDef promptExtras = new PromptExtrasDef();
    private List<CombatActionDef> combatActions = new ArrayList<>();

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @HandbookDoc("fields/scenario/entry")
    public static class Entry extends Extensible {
        private int day = 1;
        private int hour = 8;
        private int minute = 0;
        @FieldRule(required = ValidationCode.MISSING_ENTRY_LOCATION)
        private String location;
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @HandbookDoc("fields/scenario/promptExtras")
    public static class PromptExtrasDef extends Extensible {
        private String facts;
        @JsonProperty("character_agent")
        private String characterAgent;
        private String narrative;
        private String state;
        private String review;
        private String summarize;

        /** 按固定阶段键输出非空路径映射，供提示词加载与校验使用。 */
        public Map<String, String> toMap() {
            Map<String, String> out = new LinkedHashMap<>();
            putIfPresent(out, "facts", facts);
            putIfPresent(out, "character_agent", characterAgent);
            putIfPresent(out, "narrative", narrative);
            putIfPresent(out, "state", state);
            putIfPresent(out, "review", review);
            putIfPresent(out, "summarize", summarize);
            return out;
        }

        private static void putIfPresent(Map<String, String> out, String key, String value) {
            if (value != null && !value.isBlank()) out.put(key, value);
        }
    }
}
