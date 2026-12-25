package com.wanxiang.engine.scenario;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 角色卡（public.json / secret.json）的类型化 JavaBean 模型 */
public final class CharacterDef {

    private CharacterDef() {}

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @HandbookDoc("fields/character/public")
    public static class PublicFile extends Extensible {
        @FieldRule(required = ValidationCode.CHARACTER_MISSING_ID, idFormat = true)
        private String id;
        @FieldRule(required = ValidationCode.CHARACTER_MISSING_NAME, maxLength = 64, maxLengthCode = ValidationCode.CHARACTER_NAME_TOO_LONG)
        private String name;
        private String publicName;
        @FieldRule(allowedValues = {"INDIVIDUAL", "FACTION", "REGION"}, allowedValuesCode = ValidationCode.INVALID_ENUM)
        private CharacterKind kind = CharacterKind.INDIVIDUAL;
        @FieldRule(required = ValidationCode.CHARACTER_MISSING_CONTROL, allowedValues = {"PLAYER", "AI"}, allowedValuesCode = ValidationCode.CHARACTER_INVALID_CONTROL)
        private CharacterControl control;
        private List<String> templates = new ArrayList<>();
        private PublicData data = new PublicData();
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @HandbookDoc("fields/character/publicData")
    public static class PublicData extends Extensible {
        private String role;
        /** 可选：公开的常驻/所在地区 id（必须引用 world.regions 中的地区） */
        private String regionId;
        private List<String> aliases = new ArrayList<>();
        private Boolean known;
        private String gender;
        private String age;
        private String appearance;
        private Cover cover;
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @HandbookDoc("fields/character/cover")
    public static class Cover extends Extensible {
        private String name;
        private String job;
        private String language;
        private String appearance;
        private List<String> documents = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @HandbookDoc("fields/character/secret")
    public static class SecretFile extends Extensible {
        @FieldRule(required = ValidationCode.CHARACTER_ID_MISMATCH)
        private String id;
        private String trueName;
        private String trueIdentity;
        private SecretData data = new SecretData();
        private List<BeliefDef> beliefs = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @HandbookDoc("fields/character/secretData")
    public static class SecretData extends Extensible {
        /** 可选：GM 真相中的角色所在地区 id（未识破角色的隐藏位置；优先于 public.data.regionId） */
        private String regionId;
        private String persona;
        private String examples;
        @FieldRule(required = ValidationCode.CHARACTER_SECRETS_MISSING)
        private List<SecretDef> secrets = new ArrayList<>();
        private Map<String, Object> stats = new LinkedHashMap<>();
        private List<ItemDef> items = new ArrayList<>();
        private List<String> abilities = new ArrayList<>();
        private MotivesDef motives;
        private List<String> constraints = new ArrayList<>();
        private AgendaDef agenda;
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @HandbookDoc("fields/character/item")
    public static class ItemDef extends Extensible {
        private String id;
        @FieldRule(required = ValidationCode.CHARACTER_ITEM_MISSING_NAME)
        private String name;
        /** 可选：关联 world.docs.items 的 key，例如 future_brief */
        private String worldItem;
        private Integer count;
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @HandbookDoc("fields/character/motive")
    public static class MotiveDef extends Extensible {
        private String text;
        private Double weight;
        private Double urgency;
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @HandbookDoc("fields/character/motives")
    public static class MotivesDef extends Extensible {
        private MotiveDef ultimate;
        private MotiveDef arc;
        private MotiveDef current;
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @HandbookDoc("fields/character/agenda")
    public static class AgendaDef extends Extensible {
        private String title;
        private Double hoursPerStep;
        /** 步骤兼容字符串或 {summary, detail} 对象 */
        private List<Object> steps = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @HandbookDoc("fields/character/secretEntry")
    public static class SecretDef extends Extensible {
        @FieldRule(required = ValidationCode.SECRET_MISSING_ID)
        private String id;
        @FieldRule(required = ValidationCode.SECRET_MISSING_TEXT)
        private String text;
        private List<String> keywords = new ArrayList<>();
        private List<String> knownBy = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @HandbookDoc("fields/character/belief")
    public static class BeliefDef extends Extensible {
        private String text;
        @FieldRule(allowedValues = {"CORE_WORLDVIEW", "CURRENT", "COMMON"}, allowedValuesCode = ValidationCode.INVALID_BELIEF_LAYER)
        private BeliefLayer layer = BeliefLayer.CURRENT;
        private double certainty = 0.7;
        @FieldRule(allowedValues = {"TRUE", "FALSE", "UNKNOWN"}, allowedValuesCode = ValidationCode.INVALID_BELIEF_TRUTH)
        private TruthValue truthValue = TruthValue.UNKNOWN;
        private String source;
        private Boolean falsifiable;
    }

    /** relations.jsonl 单行（校验只关心引用目标） */
    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @HandbookDoc("fields/character/relation")
    public static class RelationLine extends Extensible {
        private String source;
        private String observer;
        private String subject;
        private String topic;
        private String knownAs;
        private Boolean knowsIdentity;
        private List<String> knownSecretIds;
        private String attitude;
        private String text;
        private String how;
    }

    /** 角色 JSON kind 枚举；未知字符串保留为 INVALID，由校验器报告 invalid_enum 而不是直接解析失败。 */
    public enum CharacterKind {
        INDIVIDUAL, FACTION, REGION, INVALID;

        @JsonCreator
        public static CharacterKind from(String value) {
            if (value == null) return null;
            String v = value.trim();
            for (CharacterKind kind : values()) {
                if (kind != INVALID && kind.name().equals(v)) return kind;
            }
            return INVALID;
        }
    }

    /** 角色控制类型；未知字符串保留为 INVALID，由校验器报告 character_invalid_control。 */
    public enum CharacterControl {
        PLAYER, AI, INVALID;

        @JsonCreator
        public static CharacterControl from(String value) {
            if (value == null) return null;
            String v = value.trim();
            for (CharacterControl control : values()) {
                if (control != INVALID && control.name().equals(v)) return control;
            }
            return INVALID;
        }
    }

    public enum BeliefLayer {
        CORE_WORLDVIEW, CURRENT, COMMON, INVALID;

        @JsonCreator
        public static BeliefLayer from(String value) {
            if (value == null) return null;
            String v = value.trim();
            for (BeliefLayer layer : values()) {
                if (layer != INVALID && layer.name().equals(v)) return layer;
            }
            return INVALID;
        }
    }

    public enum TruthValue {
        TRUE, FALSE, UNKNOWN, INVALID;

        @JsonCreator
        public static TruthValue from(String value) {
            if (value == null) return null;
            String v = value.trim();
            for (TruthValue truth : values()) {
                if (truth != INVALID && truth.name().equals(v)) return truth;
            }
            return INVALID;
        }
    }
}
