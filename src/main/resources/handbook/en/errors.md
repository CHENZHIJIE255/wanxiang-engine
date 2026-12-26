## anchor_event_too_long
summary: anchor.event exceeds 200 characters. Shorten the event text and put details in effects/notice.

## anchor_invalid_day
summary: anchor.day must be ≥1. Use a valid world day.

## anchor_invalid_hour
summary: anchor.hour must be 0–23. Use a valid hour.

## anchor_invalid_minute
summary: anchor.minute must be 0–59. Use a valid minute.

## anchor_missing_event
summary: Time anchor is missing non-empty event. Add the event text recorded/injected when due.

## anchor_missing_id
summary: Time anchor is missing id. Give each anchor a unique id (e.g. an_1).

## arc_endings_missing
summary: Arc has no endings; add at least one so the arc can finish.

## arc_missing_id
summary: arc.json is missing id. Add a unique arc id (e.g. a_main).

## arc_missing_title
summary: Arc is missing a title. Add non-empty title.

## arc_no_nodes
summary: Arc has no nodes. Add at least one node with ord/scene/options.

## arc_threats_missing
summary: Arc has no timed threats; add at least one for time pressure.

## clue_content_too_long
summary: Clue content exceeds 512 chars. Keep it concise and player-readable.

## clue_missing_content
summary: Clue is missing content. Add player-visible content.

## clue_missing_id
summary: Clue is missing id. Add a unique clue id (e.g. cl_1).

## clue_node_unreachable_hint
summary: Clue is attached to a node with no advance condition; add one so the clue is reachable.

## clue_unknown_node
summary: Clue references an unknown node (must be in the same arc). Use an existing node id.

## duplicate_anchor
summary: Duplicate anchor id. Give each anchor a unique id.

## duplicate_arc
summary: Duplicate arc id. Give each arc a unique id.

## duplicate_character
summary: Duplicate character id. Give each character directory a unique matching public/secret id.

## duplicate_clue
summary: Duplicate clue id (must be unique across the draft). Use a unique id.

## duplicate_ending
summary: Duplicate ending id in the arc. Use a unique ending id.

## duplicate_faction
summary: Duplicate faction id. Use a unique id in each faction file.

## duplicate_node
summary: Duplicate node id (must be unique across the draft). Use a unique id.

## duplicate_region
summary: Duplicate region id. Use a unique id in each region file.

## duplicate_secret
summary: Duplicate secret id (must be unique across the draft). Use a unique id.

## duplicate_world_fact
summary: Duplicate world fact id. Give each fact a unique id.

## empty_doc_item_key
summary: docs.items contains an empty key. Remove it or use a valid item key.

## ending_invalid_rule
summary: Ending rule has no recognized primitive; each rule requires one of flag/npc/threat.

## ending_missing_id
summary: Ending is missing id. Add a unique ending id in the arc.

## ending_missing_text
summary: Ending is missing text. Add player-facing ending text.

## node_advance_missing
summary: Node has no advance condition; add one of advanceAnyFlags/advanceOnLocation/advanceAnyKeywords instead of relying on model judgment.

## node_duplicate_ord
summary: Duplicate node ord in the arc. Use unique order numbers.

## node_invalid_ord
summary: Node ord must be a positive integer. Use ≥1.

## node_missing_id
summary: Node is missing id. Add a unique node id.

## node_missing_scene
summary: Node is missing scene. Add its scene description.

## node_no_options
summary: Node has no options; add at least one (4 recommended).

## option_invalid_kind
summary: Option kind is not talk/investigate/push/risk. Use an allowed kind.

## option_missing_text
summary: Option is missing text. Add concrete action text.

## threat_invalid_hours
summary: threat.hoursPerStep must be >0. Use a positive number of hours.

## threat_missing_name
summary: Threat is missing name. Add a non-empty name consistent with npc/ending references.

## threat_missing_steps
summary: Threat is missing steps. Add a non-empty steps list.

## threat_places_mismatch
summary: threat.places must be empty or have the same length as steps. Pad or remove places.

## threat_unknown_outcome
summary: threat.failOutcome references an unknown ending id. Use an ending id in the same arc.

## character_agenda_missing
summary: Character has no agenda; add 2-5 off-screen steps so the AI character does not stay static.

## character_beliefs_missing
summary: Character has no beliefs; add 2+ beliefs as knowledge boundaries and biases.

## character_examples_missing
summary: Character has no examples; add example lines/behavior to stabilize voice.

## character_id_mismatch
summary: public.json and secret.json ids differ. Use the same character id in both.

## character_invalid_control
summary: Character control is not PLAYER or AI. Use a valid value (only the protagonist is PLAYER).

## character_item_missing_name
summary: Character item is missing name. Add the item name.

## character_missing_control
summary: Character is missing control. Set PLAYER (protagonist only) or AI.

## character_missing_id
summary: public.json is missing id. Add a unique character id.

## character_missing_name
summary: Character is missing name. Add the canonical name.

## character_name_too_long
summary: Character name exceeds 64 chars. Shorten it.

## character_persona_missing
summary: Character has no persona; add personality, background, voice and constraints.

## character_secrets_missing
summary: Character has no secrets; add 1-3 concrete secrets (even for the protagonist) to drive exposure and tension.

## invalid_agenda_hours
summary: agenda.hoursPerStep must be >0. Use a positive number or omit it (default 2 hours/step).

## invalid_belief_certainty
summary: belief.certainty must be 0–1. Use a value in range.

## invalid_belief_layer
summary: belief.layer is not CORE_WORLDVIEW/CURRENT/COMMON. Use an allowed value.

## invalid_belief_truth
summary: belief.truthValue is not TRUE/FALSE/UNKNOWN. Use an allowed value.

## invalid_relation_json
summary: A relations.jsonl line is not valid JSON. Write one JSON object per line without trailing commas.

## read_failed
summary: Failed to read character relations.jsonl (IO/encoding/size). Check file exists, UTF-8 and ≤1MB.

## secret_missing_id
summary: Secret is missing id. Add a draft-unique secret id.

## secret_missing_text
summary: Secret is missing text. Add concrete plot truth.

## unknown_relation_field
summary: relations.jsonl contains an unknown field. Static seeds allow only source/observer/subject/topic/knownAs/knowsIdentity/knownSecretIds/attitude/text/how.

## unknown_relation_target
summary: relations.jsonl subject references an unknown character. Use an existing character id.

## unknown_secret_known_by
summary: secret.knownBy references an unknown character id. Use existing character ids (include the owner).

## file_too_large
summary: File exceeds size limit (JSON ≤2MB, text ≤1MB). Split or trim content.

## missing_file
summary: A docs/promptExtras path points to a missing file or directory. Create it or fix the relative path.

## missing_manifest
summary: Missing scenario.json. The draft/scenario root must contain scenario.json.

## missing_root
summary: Scenario root directory does not exist. Check draft/import path.

## parse_error
summary: JSON parse failed: invalid JSON, field type mismatch or package read error. Fix JSON/types; no comments, fences or trailing commas.

## path_escape
summary: A document path escapes the draft root (.. or absolute path). Use a relative path inside the draft.

## template_missing_id
summary: Template is missing id. Add a draft-unique template id.

## template_missing_name
summary: Template is missing name. Add a non-empty template name.

## template_name_too_long
summary: Template name exceeds 64 chars. Shorten it.

## invalid_enum
summary: An enum field is outside the allowed list (e.g. kind/option.kind). Use an allowed value.

## invalid_language
summary: scenario.language must be zh-CN or en. Use a valid language code.

## missing_entry_location
summary: scenario.entry is missing location. Add an existing region id.

## missing_name
summary: scenario.json is missing name. Add the scenario name.

## missing_player_card
summary: scenario.playerId references a missing character card. Create the character or fix playerId.

## missing_player_id
summary: scenario.json is missing playerId. Add the protagonist character id.

## missing_start_arc
summary: scenario.json is missing startArc. Add the starting arc id.

## player_control_invalid
summary: The character referenced by playerId does not have control=PLAYER. Ensure only the protagonist uses PLAYER.

## start_arc_missing
summary: startArc does not exist in arcs. Fix the id or create arc.json.

## unsupported_schema_version
summary: Unsupported schemaVersion (must be 1). Set schemaVersion to 1.

## unknown_entry_location
summary: scenario.entry.location does not exist in world/regions/*.json. Use an existing region id.

## unknown_party_member
summary: scenario.party references an unknown character id. Use existing AI character ids.

## faction_common_knowledge_missing
summary: Faction has no commonKnowledge; add 3-5 local/insider facts.

## faction_missing_id
summary: Faction file is missing id. Add a unique faction id.

## faction_missing_name
summary: Faction is missing name. Add faction name.

## faction_name_too_long
summary: Faction name exceeds 64 chars. Shorten it.

## inline_factions_unsupported
summary: world.json contains inline factions. Remove it and write each faction to world/factions/{id}.json.

## inline_regions_unsupported
summary: world.json contains inline regions. Remove it and write each region to world/regions/{id}.json.

## region_common_knowledge_missing
summary: Region has no commonKnowledge; add 3-5 local facts.

## region_currency_too_long
summary: region.currency exceeds 30 chars. Shorten the currency name.

## region_missing_id
summary: Region file is missing id. Add a unique region id.

## region_missing_name
summary: Region is missing name. Add region name.

## region_name_too_long
summary: Region name exceeds 64 chars. Shorten it.

## region_parent_cycle
summary: Region parentId contains a cycle. Repoint to existing parents and break the cycle.

## region_parent_self
summary: Region parentId points to itself. Use a parent region id or omit it.

## region_unknown_parent
summary: Region parentId references an unknown region. Use an existing region id.

## unknown_character_region
summary: Character regionId references an unknown region. Use an existing region id or leave empty.

## unknown_doc_faction
summary: docs.factions key is not an existing faction id. Fix the key or define the faction.

## unknown_doc_region
summary: docs.regions key is not an existing region id. Fix the key or define the region.

## unknown_fact_reference
summary: orgKnowledge.factId references an unknown world fact. Fix factId.

## unknown_field
summary: Object contains an engine-undefined field. Remove/rename it; put custom metadata under the fixed extra object.

## unknown_locked_until
summary: fact.lockedUntil references an unknown node id. Use an existing node id from any arc.

## unknown_member
summary: memberships.actorId references an unknown character. Fix actorId.

## unknown_membership_faction
summary: memberships.orgId references an unknown faction. Fix orgId.

## unknown_org_reference
summary: orgKnowledge.orgId references an unknown faction. Fix orgId.

## unknown_template_reference
summary: Character templates reference an unknown template id. Fix the id or create the template.

## unknown_world_item
summary: Item worldItem is not defined in world.docs.items. Fix the key or add the item doc mapping.

## world_doc_missing
summary: world.docs.world is not configured; add a world overview doc to enrich context.

## world_fact_locked_without_keywords
summary: A lockedUntil fact has no keywords, so the narrative guard cannot match precisely; add 2-5 distinctive keywords.

## world_fact_missing_id
summary: World fact is missing id. Add a unique fact id.

## world_fact_missing_text
summary: World fact is missing text. Add the fact text.

## world_fact_text_too_long
summary: World fact text exceeds 1024 chars. Trim it.

## world_facts_empty
summary: world.facts is empty; add durable world truths/rules to prevent drift.

## id_too_long
summary: Id exceeds 16 chars. Use 1-16 letters/digits/underscore/hyphen.

## invalid_id
summary: Id contains illegal characters. Use only letters/digits/underscore/hyphen, 1-16 chars.

## ending_rules_missing
summary: Ending has no rules or an empty rules list; add at least one rule (flag/npc/threat primitive).

## combat_action_missing_id
summary: A combat action is missing id. Add a unique id (1-16 chars) to every action.

## combat_action_duplicate_id
summary: Two combat actions share the same id. Every action id must be unique within the scenario.

## combat_action_invalid_target_mode
summary: targetMode is not SELF, SINGLE_OPPONENT, or ALL_OPPONENTS. Use an allowed value or omit it.

## combat_action_invalid_requirement
summary: A requirement has an invalid type, misses a required field, or has an empty combinator list. Fill statusId/hp/requirements/requirement according to type.

## combat_action_invalid_check
summary: The check configuration is invalid: missing attribute/formula, invalid dice formula, out-of-range modifier, or negative dc. Fix the check fields.

## combat_action_invalid_effect
summary: An effect has an invalid type/target, or ADD_STATUS/REMOVE_STATUS has no statusId. Fix the effect definition.

## combat_action_invalid_formula
summary: A condition or DAMAGE/HEAL formula cannot be parsed, has a mismatched type, uses an unregistered function/unknown variable, or uses dice in a condition. Use a valid restricted-DSL formula.
