package com.wanxiang.engine.scenario;

import com.wanxiang.engine.handbook.HandbookDoc;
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
        private String id;
        private String name;
        private String publicName;
        private String kind = "INDIVIDUAL";
        private String control;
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
        private String id;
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
        private String layer = "CURRENT";
        private double certainty = 0.7;
        private String truthValue = "UNKNOWN";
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

}
