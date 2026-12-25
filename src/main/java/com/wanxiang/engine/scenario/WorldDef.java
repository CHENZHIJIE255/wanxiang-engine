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
@HandbookDoc("fields/world")
public class WorldDef extends Extensible {
    private List<RegionDef> regions = new ArrayList<>();
    private List<FactionDef> factions = new ArrayList<>();
    private List<MembershipDef> memberships = new ArrayList<>();
    private List<OrgKnowledgeDef> orgKnowledge = new ArrayList<>();
    private List<FactDef> facts = new ArrayList<>();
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
    @HandbookDoc("fields/world/region")
    public static class RegionDef extends Extensible {
        @FieldRule(required = ValidationCode.REGION_MISSING_ID, idFormat = true)
        private String id;
        @FieldRule(required = ValidationCode.REGION_MISSING_NAME, maxLength = 64, maxLengthCode = ValidationCode.REGION_NAME_TOO_LONG)
        private String name;
        /** 可选：上级地区 id，用于 国家 → 城市 → 区 等层级（须指向同列表中的另一个地区，不能成环） */
        private String parentId;
        /** 可选：当地通用货币名称（仅作叙事/图鉴提示，不做汇率或商店结算） */
        @FieldRule(maxLength = 30, maxLengthCode = ValidationCode.REGION_CURRENCY_TOO_LONG)
        private String currency;
        private List<String> commonKnowledge = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @HandbookDoc("fields/world/faction")
    public static class FactionDef extends Extensible {
        @FieldRule(required = ValidationCode.FACTION_MISSING_ID, idFormat = true)
        private String id;
        @FieldRule(required = ValidationCode.FACTION_MISSING_NAME, maxLength = 64, maxLengthCode = ValidationCode.FACTION_NAME_TOO_LONG)
        private String name;
        private List<String> commonKnowledge = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @HandbookDoc("fields/world/membership")
    public static class MembershipDef extends Extensible {
        @FieldRule(required = ValidationCode.UNKNOWN_MEMBER)
        private String actorId;
        @FieldRule(required = ValidationCode.UNKNOWN_MEMBERSHIP_FACTION)
        private String orgId;
        private String role;
        private int clearance = 1;
        private int sinceDay = 1;
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @HandbookDoc("fields/world/orgKnowledge")
    public static class OrgKnowledgeDef extends Extensible {
        @FieldRule(required = ValidationCode.UNKNOWN_ORG_REFERENCE)
        private String orgId;
        @FieldRule(required = ValidationCode.UNKNOWN_FACT_REFERENCE)
        private String factId;
        private int minClearance = 1;
        private String source;
        private double confidence = 0.8;
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @HandbookDoc("fields/world/fact")
    public static class FactDef extends Extensible {
        @FieldRule(required = ValidationCode.WORLD_FACT_MISSING_ID, idFormat = true)
        private String id;
        @FieldRule(required = ValidationCode.WORLD_FACT_MISSING_TEXT, maxLength = 1024, maxLengthCode = ValidationCode.WORLD_FACT_TEXT_TOO_LONG)
        private String text;
        private String lockedUntil;
        private List<String> keywords = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @HandbookDoc("fields/world/anchor")
    public static class AnchorDef extends Extensible {
        @FieldRule(required = ValidationCode.ANCHOR_MISSING_ID, idFormat = true)
        private String id;
        private int day = 1;
        private int hour = 0;
        private int minute = 0;
        @FieldRule(required = ValidationCode.ANCHOR_MISSING_EVENT, maxLength = 200, maxLengthCode = ValidationCode.ANCHOR_EVENT_TOO_LONG)
        private String event;
        private String missEffect;
        /** 默认 true；false 时事件不给玩家看，只触发效果/事实上下文 */
        private Boolean visible;
        /** 真正目击/知情者（角色名或 id）；visible=true 时默认包含主角 */
        private List<String> witnessedBy = new ArrayList<>();
        /** 额外提示文本 */
        private String notice;
        /** 可选效果：flags / facts / affinity / intents / items */
        private AnchorEffectsDef effects = new AnchorEffectsDef();
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    @HandbookDoc("fields/world/anchorEffects")
    public static class AnchorEffectsDef extends Extensible {
        private Map<String, Boolean> flags = new LinkedHashMap<>();
        private List<String> facts = new ArrayList<>();
        private Map<String, Double> affinity = new LinkedHashMap<>();
        private List<IntentDef> intents = new ArrayList<>();
        private List<ItemEffectDef> items = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    @HandbookDoc("fields/world/intent")
    public static class IntentDef extends Extensible {
        private String owner;
        private String goal;
        private List<String> steps = new ArrayList<>();
        private Double hoursPerStep;
        private Integer minutesPerStep;
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    @HandbookDoc("fields/world/itemEffect")
    public static class ItemEffectDef extends Extensible {
        private String name;
        private Integer count;
        private String worldItem;
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    @HandbookDoc("fields/world/reactionWhen")
    public static class ReactionWhenDef extends Extensible {
        private String flag;
        private Boolean equals;
        private String eventContains;
        private List<String> eventContainsAny = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    @HandbookDoc("fields/world/reactionEffects")
    public static class ReactionEffectsDef extends Extensible {
        private Map<String, Boolean> flags = new LinkedHashMap<>();
        private List<String> facts = new ArrayList<>();
        private Map<String, Double> affinity = new LinkedHashMap<>();
        private List<IntentDef> intents = new ArrayList<>();
        private List<ItemEffectDef> items = new ArrayList<>();
        private String notice;
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @HandbookDoc("fields/world/reaction")
    public static class ReactionDef extends Extensible {
        private String id;
        private boolean once = true;
        private ReactionWhenDef when = new ReactionWhenDef();
        private ReactionEffectsDef effects = new ReactionEffectsDef();
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @HandbookDoc("fields/world/docs")
    public static class Docs extends Extensible {
        private String world;
        private Map<String, String> regions = new LinkedHashMap<>();
        private Map<String, String> factions = new LinkedHashMap<>();
        private Map<String, String> items = new LinkedHashMap<>();
    }
}
