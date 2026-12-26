package com.wanxiang.engine.scenario;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/** scenario.json combatActions[] 的类型化 JavaBean 模型；运行时编译为 domain.combat.ActionDef。 */
@Data
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@HandbookDoc("fields/combatAction")
public class CombatActionDef extends Extensible {
    @FieldRule(required = ValidationCode.COMBAT_ACTION_MISSING_ID, idFormat = true)
    private String id;
    private String name;
    @FieldRule(allowedValues = {"SELF", "SINGLE_OPPONENT", "ALL_OPPONENTS"},
            allowedValuesCode = ValidationCode.COMBAT_ACTION_INVALID_TARGET_MODE)
    private String targetMode = "SELF";
    private List<RequirementDef> requirements = new ArrayList<>();
    private String condition;
    private CheckDef check;
    private List<EffectDef> effects = new ArrayList<>();

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @HandbookDoc("fields/combatAction/requirement")
    public static class RequirementDef extends Extensible {
        @FieldRule(required = ValidationCode.COMBAT_ACTION_INVALID_REQUIREMENT,
                allowedValues = {"HAS_STATUS", "LACKS_STATUS", "HP_AT_LEAST", "HP_AT_MOST", "ALL", "ANY", "NOT"},
                allowedValuesCode = ValidationCode.COMBAT_ACTION_INVALID_REQUIREMENT)
        private String type;
        private String statusId;
        private Integer hp;
        private List<RequirementDef> requirements = new ArrayList<>();
        private RequirementDef requirement;
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @HandbookDoc("fields/combatAction/check")
    public static class CheckDef extends Extensible {
        @FieldRule(required = ValidationCode.COMBAT_ACTION_INVALID_CHECK)
        private String attribute;
        @FieldRule(required = ValidationCode.COMBAT_ACTION_INVALID_CHECK)
        private String formula;
        private int dc = 10;
        private int modifier = 0;
        private String reason;
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @HandbookDoc("fields/combatAction/effect")
    public static class EffectDef extends Extensible {
        @FieldRule(required = ValidationCode.COMBAT_ACTION_INVALID_EFFECT,
                allowedValues = {"DAMAGE", "HEAL", "ADD_STATUS", "REMOVE_STATUS"},
                allowedValuesCode = ValidationCode.COMBAT_ACTION_INVALID_EFFECT)
        private String type;
        @FieldRule(allowedValues = {"SELF", "TARGET"},
                allowedValuesCode = ValidationCode.COMBAT_ACTION_INVALID_EFFECT)
        private String target;
        private String formula;
        private String statusId;
    }
}
