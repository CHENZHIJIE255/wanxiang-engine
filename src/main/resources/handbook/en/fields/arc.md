## id
stage: arcs
scope: arcs/{dir}/arc.json
summary: Unique arc id (a_ prefix recommended), unique across the draft.
consequence: Referenced by scenario.startArc; missing/duplicate/invalid blocks validation
related: constraints.arc_structure, constraints.unique_ids

## kind
stage: arcs
scope: arcs/{dir}/arc.json
summary: Arc kind: MAIN / SIDEQUEST / DAILY, default SIDEQUEST.
consequence: Used for library display/classification; other values block validation

## title
stage: arcs
scope: arcs/{dir}/arc.json
summary: Arc title.
limit: Non-empty
consequence: Empty blocks validation; shown in UI/records

## windowFromHour
stage: arcs
scope: arcs/{dir}/arc.json
summary: Arc active window start hour, default 0; descriptive/config field.
limit: Integer hours
consequence: Does not auto-expire arcs; descriptive setting

## windowToHour
stage: arcs
scope: arcs/{dir}/arc.json
summary: Arc active window end hour, default 48.
limit: Integer hours; should be greater than start
consequence: Descriptive only; does not auto-trigger endings

## status
stage: arcs
scope: arcs/{dir}/arc.json
summary: Arc status, default ACTIVE; may become DONE after publish/runtime.
consequence: startArc becomes active; engine sets arc.status to DONE when an ending resolves
related: pipeline.ending_resolution

## cause
stage: arcs
scope: arcs/{dir}/arc.json
summary: Optional cause text; runtime prefers cause.md when that file exists.
consequence: Explains why the arc happens; prefer authoring cause.md too
related: constraints.arc_notes

## truth
stage: arcs
scope: arcs/{dir}/arc.json
summary: Optional GM truth text; runtime prefers truth.md when that file exists.
consequence: GM-only truth never shown directly to players; prefer authoring truth.md too
related: constraints.arc_notes, concepts.public_secret

## nodes
stage: arcs
scope: arcs/{dir}/arc.json
summary: Node list (at least 1), advanced in ascending ord order.
consequence: Each node needs id/ord/scene/options; no nodes blocks validation; runtime tracks current node by ord index
related: fields.arc.node.ord, pipeline.node_advance, constraints.arc_structure

## endings
stage: arcs
scope: arcs/{dir}/arc.json
summary: Ending list checked in order, first match wins (empty warns).
consequence: Each ending is resolved from flag/npc/threat rule primitives; if none match, nodes/time keep advancing
related: fields.arc.ending.rules, pipeline.ending_resolution, rules.ending_rules

## clues
stage: arcs
scope: arcs/{dir}/arc.json
summary: Clue list; unlocked when the player reaches clue.nodeId.
consequence: Clues must bind a node in the same arc, be player-visible, ≤512 chars; unlocked clues enter context/clue views
related: fields.arc.clue.nodeId, pipeline.clue_unlock

## threats
stage: arcs
scope: arcs/{dir}/arc.json
summary: Threat list creating time pressure (empty warns).
consequence: Each threat advances by hoursPerStep and triggers failOutcome ending at the last step; captured/dead freezes it
related: fields.arc.threat.hoursPerStep, fields.arc.threat.failOutcome, pipeline.threat_progression, constraints.threat_structure
