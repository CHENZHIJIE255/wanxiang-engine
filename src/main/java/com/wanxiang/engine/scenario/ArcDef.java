package com.wanxiang.engine.scenario;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/** arcs/<id>/arc.json 的类型化 JavaBean 模型 */
@Data
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
@HandbookDoc("fields/arc")
public class ArcDef extends Extensible {
    @FieldRule(required = ValidationCode.ARC_MISSING_ID, idFormat = true)
    private String id;
    @FieldRule(allowedValues = {"MAIN", "SIDEQUEST", "DAILY"}, allowedValuesCode = ValidationCode.INVALID_ENUM)
    private String kind = "SIDEQUEST";
    @FieldRule(required = ValidationCode.ARC_MISSING_TITLE)
    private String title;
    private int windowFromHour = 0;
    private int windowToHour = 48;
    private String status = "ACTIVE";
    private String cause;
    private String truth;
    @FieldRule(required = ValidationCode.ARC_NO_NODES)
    private List<NodeDef> nodes = new ArrayList<>();
    private List<EndingDef> endings = new ArrayList<>();
    private List<ClueDef> clues = new ArrayList<>();
    private List<ThreatDef> threats = new ArrayList<>();

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @HandbookDoc("fields/arc/node")
    public static class NodeDef extends Extensible {
        @FieldRule(required = ValidationCode.NODE_MISSING_ID, idFormat = true)
        private String id;
        @FieldRule(required = ValidationCode.NODE_INVALID_ORD)
        private int ord;
        @FieldRule(required = ValidationCode.NODE_MISSING_SCENE)
        private String scene;
        @FieldRule(required = ValidationCode.NODE_NO_OPTIONS)
        private List<OptionDef> options = new ArrayList<>();
        private String goal;
        private List<String> advanceAnyFlags = new ArrayList<>();
        private List<String> advanceOnLocation = new ArrayList<>();
        private List<String> advanceAnyKeywords = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @HandbookDoc("fields/arc/option")
    public static class OptionDef extends Extensible {
        @FieldRule(allowedValues = {"talk", "investigate", "push", "risk"}, allowedValuesCode = ValidationCode.OPTION_INVALID_KIND)
        private String kind = "talk";
        @FieldRule(required = ValidationCode.OPTION_MISSING_TEXT)
        private String text;
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @HandbookDoc("fields/arc/clue")
    public static class ClueDef extends Extensible {
        @FieldRule(required = ValidationCode.CLUE_MISSING_ID, idFormat = true)
        private String id;
        @FieldRule(required = ValidationCode.CLUE_UNKNOWN_NODE)
        private String nodeId;
        @FieldRule(required = ValidationCode.CLUE_MISSING_CONTENT, maxLength = 512, maxLengthCode = ValidationCode.CLUE_CONTENT_TOO_LONG)
        private String content;
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @HandbookDoc("fields/arc/ending")
    public static class EndingDef extends Extensible {
        @FieldRule(required = ValidationCode.ENDING_MISSING_ID)
        private String id;
        private String cond;
        private String match;
        private String result;
        @FieldRule(required = ValidationCode.ENDING_RULES_MISSING)
        private List<EndingRuleDef> rules = new ArrayList<>();
        @FieldRule(required = ValidationCode.ENDING_MISSING_TEXT)
        private String text;
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @HandbookDoc("fields/arc/endingRule")
    public static class EndingRuleDef extends Extensible {
        private String flag;
        private Boolean equals;
        private List<List<String>> evidenceAll = new ArrayList<>();
        private List<String> evidenceAny = new ArrayList<>();
        private String npc;
        @JsonProperty("in")
        private List<String> inStatus;
        private String threat;
        private Boolean completed;
        private String hint;
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @HandbookDoc("fields/arc/threat")
    public static class ThreatDef extends Extensible {
        @FieldRule(required = ValidationCode.THREAT_MISSING_NAME)
        private String name;
        @FieldRule(required = ValidationCode.THREAT_MISSING_STEPS)
        private List<Object> steps = new ArrayList<>();
        private double hoursPerStep = 2.0;
        private String failOutcome;
        private List<String> places = new ArrayList<>();
    }
}
