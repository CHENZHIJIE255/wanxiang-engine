package com.wanxiang.engine.scenario;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 校验问题码唯一注册表：validator 通过枚举产生 issue，百科从同一注册表派生错误级别、
 * 关联字段/文档与字段的 errorCodes 列表；不要在其他地方手写维护 code 列表。
 */
public enum ValidationCode {
    ANCHOR_EVENT_TOO_LONG("anchor_event_too_long", Severity.ERROR, List.of("fields.world.anchor.event", "fields.world.anchors")),
    ANCHOR_INVALID_DAY("anchor_invalid_day", Severity.ERROR, List.of("fields.world.anchor.day", "fields.world.anchors")),
    ANCHOR_INVALID_HOUR("anchor_invalid_hour", Severity.ERROR, List.of("fields.world.anchor.hour", "fields.world.anchors")),
    ANCHOR_INVALID_MINUTE("anchor_invalid_minute", Severity.ERROR, List.of("fields.world.anchor.minute", "fields.world.anchors")),
    ANCHOR_MISSING_EVENT("anchor_missing_event", Severity.ERROR, List.of("fields.world.anchor.event", "fields.world.anchors")),
    ANCHOR_MISSING_ID("anchor_missing_id", Severity.ERROR, List.of("fields.world.anchor.id", "fields.world.anchors")),
    ARC_ENDINGS_MISSING("arc_endings_missing", Severity.WARNING, List.of("fields.arc.endings", "constraints.ending_structure")),
    ARC_MISSING_ID("arc_missing_id", Severity.ERROR, List.of("fields.arc.id")),
    ARC_MISSING_TITLE("arc_missing_title", Severity.ERROR, List.of("fields.arc.title")),
    ARC_NO_NODES("arc_no_nodes", Severity.ERROR, List.of("fields.arc.nodes", "constraints.arc_structure")),
    ARC_THREATS_MISSING("arc_threats_missing", Severity.WARNING, List.of("fields.arc.threats", "constraints.threat_structure")),
    CHARACTER_AGENDA_MISSING("character_agenda_missing", Severity.WARNING, List.of("fields.character.agenda.steps", "pipeline.agenda_offscreen", "fields.character.secretData.agenda")),
    CHARACTER_BELIEFS_MISSING("character_beliefs_missing", Severity.WARNING, List.of("fields.character.secret.beliefs")),
    CHARACTER_EXAMPLES_MISSING("character_examples_missing", Severity.WARNING, List.of("fields.character.secretData.examples")),
    CHARACTER_ID_MISMATCH("character_id_mismatch", Severity.ERROR, List.of("fields.character.public.id", "fields.character.secret.id")),
    CHARACTER_INVALID_CONTROL("character_invalid_control", Severity.ERROR, List.of("fields.character.public.control")),
    CHARACTER_ITEM_MISSING_NAME("character_item_missing_name", Severity.ERROR, List.of("fields.character.item.name")),
    CHARACTER_MISSING_CONTROL("character_missing_control", Severity.ERROR, List.of("fields.character.public.control")),
    CHARACTER_MISSING_ID("character_missing_id", Severity.ERROR, List.of("fields.character.public.id")),
    CHARACTER_MISSING_NAME("character_missing_name", Severity.ERROR, List.of("fields.character.public.name")),
    CHARACTER_NAME_TOO_LONG("character_name_too_long", Severity.ERROR, List.of("fields.character.public.name")),
    CHARACTER_PERSONA_MISSING("character_persona_missing", Severity.WARNING, List.of("fields.character.secretData.persona")),
    CHARACTER_SECRETS_MISSING("character_secrets_missing", Severity.WARNING, List.of("fields.character.secretData.secrets")),
    CLUE_CONTENT_TOO_LONG("clue_content_too_long", Severity.ERROR, List.of("fields.arc.clue.content", "fields.arc.clues")),
    CLUE_MISSING_CONTENT("clue_missing_content", Severity.ERROR, List.of("fields.arc.clue.content", "fields.arc.clues")),
    CLUE_MISSING_ID("clue_missing_id", Severity.ERROR, List.of("fields.arc.clue.id", "fields.arc.clues")),
    CLUE_NODE_UNREACHABLE_HINT("clue_node_unreachable_hint", Severity.WARNING, List.of("fields.arc.node.advanceAnyFlags", "pipeline.clue_unlock", "fields.arc.clues")),
    CLUE_UNKNOWN_NODE("clue_unknown_node", Severity.ERROR, List.of("fields.arc.clue.nodeId", "fields.arc.clues")),
    COMBAT_ACTION_MISSING_ID("combat_action_missing_id", Severity.ERROR, List.of("fields.scenario.combatActions", "fields.combatAction.id")),
    COMBAT_ACTION_DUPLICATE_ID("combat_action_duplicate_id", Severity.ERROR, List.of("fields.scenario.combatActions", "fields.combatAction.id")),
    COMBAT_ACTION_INVALID_TARGET_MODE("combat_action_invalid_target_mode", Severity.ERROR, List.of("fields.scenario.combatActions", "fields.combatAction.targetMode")),
    COMBAT_ACTION_INVALID_REQUIREMENT("combat_action_invalid_requirement", Severity.ERROR, List.of("fields.scenario.combatActions", "fields.combatAction.requirements", "fields.combatAction.requirement.type", "fields.combatAction.requirement.statusId", "fields.combatAction.requirement.hp", "fields.combatAction.requirement.requirements", "fields.combatAction.requirement.requirement")),
    COMBAT_ACTION_INVALID_CHECK("combat_action_invalid_check", Severity.ERROR, List.of("fields.scenario.combatActions", "fields.combatAction.check", "fields.combatAction.check.attribute", "fields.combatAction.check.formula", "fields.combatAction.check.dc", "fields.combatAction.check.modifier", "fields.combatAction.check.reason")),
    COMBAT_ACTION_INVALID_EFFECT("combat_action_invalid_effect", Severity.ERROR, List.of("fields.scenario.combatActions", "fields.combatAction.effects", "fields.combatAction.effect.type", "fields.combatAction.effect.target", "fields.combatAction.effect.statusId")),
    COMBAT_ACTION_INVALID_FORMULA("combat_action_invalid_formula", Severity.ERROR, List.of("fields.scenario.combatActions", "fields.combatAction.condition", "fields.combatAction.effect.formula")),
    DUPLICATE_ANCHOR("duplicate_anchor", Severity.ERROR, List.of("fields.world.anchor.id", "fields.world.anchors")),
    DUPLICATE_ARC("duplicate_arc", Severity.ERROR, List.of("fields.arc.id")),
    DUPLICATE_CHARACTER("duplicate_character", Severity.ERROR, List.of("fields.character.public.id")),
    DUPLICATE_CLUE("duplicate_clue", Severity.ERROR, List.of("fields.arc.clue.id", "fields.arc.clues")),
    DUPLICATE_ENDING("duplicate_ending", Severity.ERROR, List.of("fields.arc.ending.id", "fields.arc.endings")),
    DUPLICATE_FACTION("duplicate_faction", Severity.ERROR, List.of("fields.world.faction.id")),
    DUPLICATE_NODE("duplicate_node", Severity.ERROR, List.of("fields.arc.node.id", "fields.arc.nodes")),
    DUPLICATE_REGION("duplicate_region", Severity.ERROR, List.of("fields.world.region.id")),
    DUPLICATE_SECRET("duplicate_secret", Severity.ERROR, List.of("fields.character.secretEntry.id", "fields.character.secretData.secrets")),
    DUPLICATE_WORLD_FACT("duplicate_world_fact", Severity.ERROR, List.of("fields.world.fact.id", "fields.world.facts")),
    EMPTY_DOC_ITEM_KEY("empty_doc_item_key", Severity.ERROR, List.of("fields.world.docs.items", "fields.world.docs")),
    ENDING_INVALID_RULE("ending_invalid_rule", Severity.ERROR, List.of("fields.arc.endingRule.flag", "rules.ending_rules", "fields.arc.ending.rules", "fields.arc.endingRule.npc", "fields.arc.endingRule.threat", "fields.arc.endings")),
    ENDING_MISSING_ID("ending_missing_id", Severity.ERROR, List.of("fields.arc.ending.id", "fields.arc.endings")),
    ENDING_MISSING_TEXT("ending_missing_text", Severity.ERROR, List.of("fields.arc.ending.text", "fields.arc.endings")),
    FACTION_COMMON_KNOWLEDGE_MISSING("faction_common_knowledge_missing", Severity.WARNING, List.of("fields.world.faction.commonKnowledge", "constraints.common_knowledge")),
    FACTION_MISSING_ID("faction_missing_id", Severity.ERROR, List.of("fields.world.faction.id")),
    FACTION_MISSING_NAME("faction_missing_name", Severity.ERROR, List.of("fields.world.faction.name")),
    FACTION_NAME_TOO_LONG("faction_name_too_long", Severity.ERROR, List.of("fields.world.faction.name")),
    FILE_TOO_LARGE("file_too_large", Severity.ERROR, List.of("rules.file_limits", "concepts.package", "fields.scenario.promptExtras", "fields.scenario.promptExtras.character_agent", "fields.scenario.promptExtras.facts", "fields.scenario.promptExtras.narrative", "fields.scenario.promptExtras.review", "fields.scenario.promptExtras.state", "fields.scenario.promptExtras.summarize")),
    ID_TOO_LONG("id_too_long", Severity.ERROR, List.of("rules.id_format", "fields.arc.clue.id", "fields.arc.id", "fields.arc.node.id", "fields.character.public.id", "fields.template.id", "fields.world.anchor.id", "fields.world.fact.id", "fields.world.faction.id", "fields.world.region.id")),
    INLINE_FACTIONS_UNSUPPORTED("inline_factions_unsupported", Severity.ERROR, List.of("fields.world.factions", "constraints.world_split_files")),
    INLINE_REGIONS_UNSUPPORTED("inline_regions_unsupported", Severity.ERROR, List.of("fields.world.regions", "constraints.world_split_files")),
    INVALID_AGENDA_HOURS("invalid_agenda_hours", Severity.ERROR, List.of("fields.character.agenda.hoursPerStep", "fields.character.secretData.agenda")),
    INVALID_BELIEF_CERTAINTY("invalid_belief_certainty", Severity.ERROR, List.of("fields.character.belief.certainty")),
    INVALID_BELIEF_LAYER("invalid_belief_layer", Severity.ERROR, List.of("fields.character.belief.layer")),
    INVALID_BELIEF_TRUTH("invalid_belief_truth", Severity.ERROR, List.of("fields.character.belief.truthValue")),
    INVALID_ENUM("invalid_enum", Severity.ERROR, List.of("fields.arc.option.kind", "fields.character.public.kind", "fields.arc.kind")),
    INVALID_ID("invalid_id", Severity.ERROR, List.of("rules.id_format", "fields.arc.clue.id", "fields.arc.id", "fields.arc.node.id", "fields.character.public.id", "fields.template.id", "fields.world.anchor.id", "fields.world.fact.id", "fields.world.faction.id", "fields.world.region.id")),
    INVALID_LANGUAGE("invalid_language", Severity.ERROR, List.of("fields.scenario.language")),
    INVALID_RELATION_JSON("invalid_relation_json", Severity.ERROR, List.of("fields.character.relation.observer")),
    MISSING_ENTRY_LOCATION("missing_entry_location", Severity.ERROR, List.of("fields.scenario.entry.location", "fields.scenario.entry")),
    MISSING_FILE("missing_file", Severity.ERROR, List.of("fields.world.docs.world", "rules.prompt_extras", "fields.scenario.promptExtras", "fields.scenario.promptExtras.character_agent", "fields.scenario.promptExtras.facts", "fields.scenario.promptExtras.narrative", "fields.scenario.promptExtras.review", "fields.scenario.promptExtras.state", "fields.scenario.promptExtras.summarize", "fields.world.docs", "fields.world.docs.factions", "fields.world.docs.items", "fields.world.docs.regions")),
    MISSING_MANIFEST("missing_manifest", Severity.ERROR, List.of("concepts.package")),
    MISSING_NAME("missing_name", Severity.ERROR, List.of("fields.scenario.name")),
    MISSING_PLAYER_CARD("missing_player_card", Severity.ERROR, List.of("fields.scenario.playerId", "constraints.character_ids")),
    MISSING_PLAYER_ID("missing_player_id", Severity.ERROR, List.of("fields.scenario.playerId")),
    MISSING_ROOT("missing_root", Severity.ERROR, List.of("concepts.package")),
    MISSING_START_ARC("missing_start_arc", Severity.ERROR, List.of("fields.scenario.startArc")),
    NODE_ADVANCE_MISSING("node_advance_missing", Severity.WARNING, List.of("fields.arc.node.advanceAnyFlags", "pipeline.node_advance", "fields.arc.node.advanceAnyKeywords", "fields.arc.nodes")),
    NODE_DUPLICATE_ORD("node_duplicate_ord", Severity.ERROR, List.of("fields.arc.node.ord", "fields.arc.nodes")),
    NODE_INVALID_ORD("node_invalid_ord", Severity.ERROR, List.of("fields.arc.node.ord", "fields.arc.nodes")),
    NODE_MISSING_ID("node_missing_id", Severity.ERROR, List.of("fields.arc.node.id", "fields.arc.nodes")),
    NODE_MISSING_SCENE("node_missing_scene", Severity.ERROR, List.of("fields.arc.node.scene", "fields.arc.nodes")),
    NODE_NO_OPTIONS("node_no_options", Severity.ERROR, List.of("fields.arc.node.options", "fields.arc.nodes")),
    OPTION_INVALID_KIND("option_invalid_kind", Severity.ERROR, List.of("fields.arc.option.kind", "fields.arc.node.options")),
    OPTION_MISSING_TEXT("option_missing_text", Severity.ERROR, List.of("fields.arc.option.text", "fields.arc.node.options")),
    PARSE_ERROR("parse_error", Severity.ERROR, List.of("rules.file_limits", "concepts.package")),
    PATH_ESCAPE("path_escape", Severity.ERROR, List.of("rules.file_limits", "constraints.world_docs", "fields.scenario.promptExtras", "fields.scenario.promptExtras.character_agent", "fields.scenario.promptExtras.facts", "fields.scenario.promptExtras.narrative", "fields.scenario.promptExtras.review", "fields.scenario.promptExtras.state", "fields.scenario.promptExtras.summarize", "fields.world.docs", "fields.world.docs.factions", "fields.world.docs.items", "fields.world.docs.regions", "fields.world.docs.world")),
    PLAYER_CONTROL_INVALID("player_control_invalid", Severity.ERROR, List.of("fields.scenario.playerId", "fields.character.public.control")),
    READ_FAILED("read_failed", Severity.ERROR, List.of("constraints.relation_seeds")),
    REGION_COMMON_KNOWLEDGE_MISSING("region_common_knowledge_missing", Severity.WARNING, List.of("fields.world.region.commonKnowledge", "constraints.common_knowledge")),
    REGION_CURRENCY_TOO_LONG("region_currency_too_long", Severity.ERROR, List.of("fields.world.region.currency")),
    REGION_MISSING_ID("region_missing_id", Severity.ERROR, List.of("fields.world.region.id")),
    REGION_MISSING_NAME("region_missing_name", Severity.ERROR, List.of("fields.world.region.name")),
    REGION_NAME_TOO_LONG("region_name_too_long", Severity.ERROR, List.of("fields.world.region.name")),
    REGION_PARENT_CYCLE("region_parent_cycle", Severity.ERROR, List.of("fields.world.region.parentId", "constraints.region_hierarchy")),
    REGION_PARENT_SELF("region_parent_self", Severity.ERROR, List.of("fields.world.region.parentId")),
    REGION_UNKNOWN_PARENT("region_unknown_parent", Severity.ERROR, List.of("fields.world.region.parentId")),
    SECRET_MISSING_ID("secret_missing_id", Severity.ERROR, List.of("fields.character.secretEntry.id", "fields.character.secretData.secrets")),
    SECRET_MISSING_TEXT("secret_missing_text", Severity.ERROR, List.of("fields.character.secretEntry.text", "fields.character.secretData.secrets")),
    START_ARC_MISSING("start_arc_missing", Severity.ERROR, List.of("fields.scenario.startArc")),
    TEMPLATE_MISSING_ID("template_missing_id", Severity.ERROR, List.of("fields.template.id")),
    TEMPLATE_MISSING_NAME("template_missing_name", Severity.ERROR, List.of("fields.template.name")),
    TEMPLATE_NAME_TOO_LONG("template_name_too_long", Severity.ERROR, List.of("fields.template.name")),
    THREAT_INVALID_HOURS("threat_invalid_hours", Severity.ERROR, List.of("fields.arc.threat.hoursPerStep", "fields.arc.threats")),
    THREAT_MISSING_NAME("threat_missing_name", Severity.ERROR, List.of("fields.arc.threat.name", "fields.arc.threats")),
    THREAT_MISSING_STEPS("threat_missing_steps", Severity.ERROR, List.of("fields.arc.threat.steps", "fields.arc.threats")),
    THREAT_PLACES_MISMATCH("threat_places_mismatch", Severity.ERROR, List.of("fields.arc.threat.places", "fields.arc.threats")),
    THREAT_UNKNOWN_OUTCOME("threat_unknown_outcome", Severity.ERROR, List.of("fields.arc.threat.failOutcome", "fields.arc.threats")),
    UNKNOWN_CHARACTER_REGION("unknown_character_region", Severity.ERROR, List.of("fields.character.publicData.regionId", "fields.character.secretData.regionId")),
    UNKNOWN_DOC_FACTION("unknown_doc_faction", Severity.ERROR, List.of("fields.world.docs.factions", "fields.world.docs")),
    UNKNOWN_DOC_REGION("unknown_doc_region", Severity.ERROR, List.of("fields.world.docs.regions", "fields.world.docs")),
    UNKNOWN_ENTRY_LOCATION("unknown_entry_location", Severity.ERROR, List.of("fields.scenario.entry.location", "constraints.region_hierarchy", "fields.scenario.entry")),
    UNKNOWN_FACT_REFERENCE("unknown_fact_reference", Severity.ERROR, List.of("fields.world.orgKnowledge.factId", "fields.world.orgKnowledge")),
    UNKNOWN_FIELD("unknown_field", Severity.ERROR, List.of("rules.unknown_fields", "fields.extensible.extra", "fields.scenario.promptExtras")),
    UNKNOWN_LOCKED_UNTIL("unknown_locked_until", Severity.ERROR, List.of("fields.world.fact.lockedUntil")),
    UNKNOWN_MEMBER("unknown_member", Severity.ERROR, List.of("fields.world.membership.actorId", "fields.world.memberships")),
    UNKNOWN_MEMBERSHIP_FACTION("unknown_membership_faction", Severity.ERROR, List.of("fields.world.membership.orgId", "fields.world.memberships")),
    UNKNOWN_ORG_REFERENCE("unknown_org_reference", Severity.ERROR, List.of("fields.world.orgKnowledge.orgId", "fields.world.orgKnowledge")),
    UNKNOWN_PARTY_MEMBER("unknown_party_member", Severity.ERROR, List.of("fields.scenario.party")),
    UNKNOWN_RELATION_FIELD("unknown_relation_field", Severity.ERROR, List.of("fields.character.relation.subject", "constraints.relation_seeds")),
    UNKNOWN_RELATION_TARGET("unknown_relation_target", Severity.ERROR, List.of("fields.character.relation.subject")),
    UNKNOWN_SECRET_KNOWN_BY("unknown_secret_known_by", Severity.ERROR, List.of("fields.character.secretEntry.knownBy")),
    UNKNOWN_TEMPLATE_REFERENCE("unknown_template_reference", Severity.ERROR, List.of("fields.character.public.templates")),
    UNKNOWN_WORLD_ITEM("unknown_world_item", Severity.ERROR, List.of("fields.character.item.worldItem", "rules.items_inventory", "fields.world.itemEffect.worldItem")),
    UNSUPPORTED_SCHEMA_VERSION("unsupported_schema_version", Severity.ERROR, List.of("fields.scenario.schemaVersion")),
    WORLD_DOC_MISSING("world_doc_missing", Severity.WARNING, List.of("fields.world.docs.world", "constraints.world_docs", "fields.world.docs")),
    WORLD_FACT_LOCKED_WITHOUT_KEYWORDS("world_fact_locked_without_keywords", Severity.WARNING, List.of("fields.world.fact.keywords", "constraints.world_fact_locking", "fields.world.fact.lockedUntil")),
    WORLD_FACT_MISSING_ID("world_fact_missing_id", Severity.ERROR, List.of("fields.world.fact.id", "fields.world.facts")),
    WORLD_FACT_MISSING_TEXT("world_fact_missing_text", Severity.ERROR, List.of("fields.world.fact.text")),
    WORLD_FACT_TEXT_TOO_LONG("world_fact_text_too_long", Severity.ERROR, List.of("fields.world.fact.text")),
    WORLD_FACTS_EMPTY("world_facts_empty", Severity.WARNING, List.of("fields.world.facts")),
    ENDING_RULES_MISSING("ending_rules_missing", Severity.ERROR, List.of("fields.arc.ending.rules", "rules.ending_rules", "constraints.ending_structure")),

    /** 表示未声明规则/无错误码的占位常量，不参与文档与校验。 */
    NONE("", Severity.ERROR, List.of());

    public enum Severity { ERROR, WARNING }

    private final String code;
    private final Severity severity;
    private final List<String> relatedDocs;

    ValidationCode(String code, Severity severity, List<String> relatedDocs) {
        this.code = code;
        this.severity = severity;
        this.relatedDocs = List.copyOf(relatedDocs);
    }

    public String code() { return code; }
    public Severity severity() { return severity; }
    public List<String> relatedDocs() { return relatedDocs; }
    public boolean isWarning() { return severity == Severity.WARNING; }

    private static final Map<String, ValidationCode> BY_CODE = buildIndex();

    private static Map<String, ValidationCode> buildIndex() {
        Map<String, ValidationCode> map = new LinkedHashMap<>();
        for (ValidationCode value : values()) {
            if (value == NONE) continue;
            if (map.putIfAbsent(value.code, value) != null) {
                throw new IllegalStateException("Duplicate validation code: " + value.code);
            }
        }
        return Map.copyOf(map);
    }

    public static ValidationCode byCode(String code) {
        ValidationCode value = BY_CODE.get(code);
        if (value == null) throw new IllegalArgumentException("Unknown validation code: " + code);
        return value;
    }
}
