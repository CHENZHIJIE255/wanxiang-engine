package com.wanxiang.engine.scenario;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AccessLevel;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** world/world.json 的类型化 JavaBean 模型 */
@Data
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class WorldDef extends Extensible {
    private List<RegionDef> regions = new ArrayList<>();
    private List<FactionDef> factions = new ArrayList<>();
    private List<MembershipDef> memberships = new ArrayList<>();
    private List<OrgKnowledgeDef> orgKnowledge = new ArrayList<>();
    private List<FactDef> facts = new ArrayList<>();
    private List<String> protectedCharacters = new ArrayList<>();
    private List<AnchorDef> anchors = new ArrayList<>();
    private Docs docs = new Docs();
    private List<ReactionDef> reactions = new ArrayList<>();
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    @JsonIgnore
    private boolean inlineRegionsPresent;
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    @JsonIgnore
    private boolean inlineFactionsPresent;

    @JsonIgnore
    public boolean hasInlineRegions() {
        return inlineRegionsPresent;
    }

    @JsonIgnore
    public void setInlineRegionsPresent(boolean value) {
        this.inlineRegionsPresent = value;
    }

    @JsonIgnore
    public boolean hasInlineFactions() {
        return inlineFactionsPresent;
    }

    @JsonIgnore
    public void setInlineFactionsPresent(boolean value) {
        this.inlineFactionsPresent = value;
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class RegionDef extends Extensible {
        private String id;
        private String name;
        /** 可选：上级地区 id，用于 国家 → 城市 → 区 等层级（须指向同列表中的另一个地区，不能成环） */
        private String parentId;
        /** 可选：当地通用货币名称（仅作叙事/图鉴提示，不做汇率或商店结算） */
        private String currency;
        private Map<String, Object> state = new LinkedHashMap<>();
        private List<String> commonKnowledge = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FactionDef extends Extensible {
        private String id;
        private String name;
        private List<String> commonKnowledge = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class MembershipDef extends Extensible {
        private String actorId;
        private String orgId;
        private String role;
        private int clearance = 1;
        private int sinceDay = 1;
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class OrgKnowledgeDef extends Extensible {
        private String orgId;
        private String factId;
        private int minClearance = 1;
        private String source;
        private double confidence = 0.8;
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FactDef extends Extensible {
        private String id;
        private String text;
        private String lockedUntil;
        private List<String> keywords = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class AnchorDef extends Extensible {
        private String id;
        private int day = 1;
        private int hour = 0;
        private int minute = 0;
        private String event;
        private String missEffect;
        /** 默认 true；false 时事件不给玩家看，只触发效果/事实上下文 */
        private Boolean visible;
        /** 真正目击/知情者（角色名或 id）；visible=true 时默认包含主角 */
        private List<String> witnessedBy = new ArrayList<>();
        /** 额外提示文本 */
        private String notice;
        /** 可选效果：flags / facts / affinity / intents / items */
        private Map<String, Object> effects = new LinkedHashMap<>();
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class ReactionDef extends Extensible {
        private String id;
        private Map<String, Object> when = new LinkedHashMap<>();
        private Map<String, Object> effects = new LinkedHashMap<>();
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Docs extends Extensible {
        private String world;
        private Map<String, String> regions = new LinkedHashMap<>();
        private Map<String, String> factions = new LinkedHashMap<>();
        private Map<String, String> items = new LinkedHashMap<>();
    }
}
