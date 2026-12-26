## schemaVersion
stage: world_skeleton
scope: scenario.json
summary: Scenario package schema version; only 1 is supported (defaults to 1 when omitted).
limit: Must be 1
consequence: Other values block validation/import/publish

## language
stage: world_skeleton
scope: scenario.json
summary: Primary scenario language (zh-CN or en), default zh-CN; selects runtime prompt language.
consequence: Runtime facts/character/narrative/review prompts load by this value; mismatching content language causes drift
related: rules.language

## scenarioId
stage: world_skeleton
scope: scenario.json
summary: Optional scenario library id; publishing overwrites it with a newly generated id.
limit: Optional; do not rely on a hand-written value after publishing
consequence: Draft value is replaced on publish; never reference it from other files

## name
stage: world_skeleton
scope: scenario.json
summary: Scenario display name shown in the library and UI.
limit: Non-empty; keep ≤64 chars
consequence: Empty value blocks validation; used as initial published name

## version
stage: world_skeleton
scope: scenario.json
summary: Author-defined scenario version string (e.g. 0.1.0), informational only.
consequence: Does not affect engine logic or save compatibility

## description
stage: world_skeleton
scope: scenario.json
summary: Short pitch/premise shown in the library; may state tone, era and core conflict.
consequence: Not automatically injected into role-play prompts; put style guidance in world docs or promptExtras

## entry
stage: world_skeleton
scope: scenario.json
summary: Opening clock and location (day/hour/minute/location).
consequence: Sets opening turn clock, initial location and visited region; reset returns here
related: fields.scenario.entry.day, fields.scenario.entry.hour, fields.scenario.entry.minute, fields.scenario.entry.location, pipeline.turn

## playerId
stage: characters
scope: scenario.json
summary: Protagonist character id; must match an existing character with control=PLAYER.
limit: Must reference an existing character; that character's control must be PLAYER
consequence: Becomes the runtime protagonist with the only dynamic inventory; only one PLAYER is allowed; missing/non-PLAYER blocks validation
related: fields.character.public.control, constraints.character_readiness, constraints.character_ids

## startArc
stage: arcs
scope: scenario.json
summary: Starting arc id existing in arcs/*/arc.json; becomes the active arc at game start.
limit: Must be an existing arc id
consequence: Node progression, ending derivation and threat clocks run on this arc; missing id blocks validation
related: constraints.arc_structure, pipeline.node_advance, pipeline.ending_resolution

## party
stage: characters
scope: scenario.json
summary: Optional list of initial AI companion character ids.
limit: Each entry must be an existing character id
consequence: Start in the party and on-scene lists for character agents; unknown ids block validation; do not include the protagonist
related: constraints.character_ids

## promptExtras
stage: world_docs
scope: scenario.json
summary: Optional per-stage prompt-extension file map (six fixed fields).
consequence: Appended as low-priority scenario extras to that stage prompt; files must exist inside the draft and be ≤1MB
related: fields.scenario.promptExtras.narrative, rules.prompt_extras, constraints.prompt_extras_structure

## combatActions
stage: rules
scope: scenario.json
summary: Optional list of combat action/skill definitions registered alongside built-in basic attack and defend.
limit: Array; each entry needs a unique id and restricted rule-DSL formulas
consequence: Conditions and effect formulas are compiled and type-checked when the scenario loads; invalid definitions block validation/loading; old scenarios without this field only use built-in actions
related: fields.combatAction.id, fields.combatAction.condition, fields.combatAction.effects
