package com.wanxiang.engine.scenario;

import com.wanxiang.engine.handbook.HandbookDoc;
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
    private String id;
    private String kind = "SIDEQUEST";
    private String title;
    private int windowFromHour = 0;
    private int windowToHour = 48;
    private String status = "ACTIVE";
    private String cause;
    private String truth;
    private List<NodeDef> nodes = new ArrayList<>();
    private List<EndingDef> endings = new ArrayList<>();
    private List<ClueDef> clues = new ArrayList<>();
    private List<ThreatDef> threats = new ArrayList<>();

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @HandbookDoc("fields/arc/node")
    public static class NodeDef extends Extensible {
        private String id;
        private int ord;
        private String scene;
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
        private String kind = "talk";
        private String text;
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @HandbookDoc("fields/arc/clue")
    public static class ClueDef extends Extensible {
        private String id;
        private String nodeId;
        private String content;
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @HandbookDoc("fields/arc/ending")
    public static class EndingDef extends Extensible {
        private String id;
        private String cond;
        private String match;
        private String result;
        private List<EndingRuleDef> rules = new ArrayList<>();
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
        private String name;
        private List<Object> steps = new ArrayList<>();
        private double hoursPerStep = 2.0;
        private String failOutcome;
        private List<String> places = new ArrayList<>();
    }
}
