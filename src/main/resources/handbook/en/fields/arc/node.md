## id
stage: arcs
scope: arcs/{dir}/arc.json nodes[]
summary: Unique node id (short ids like n1 recommended), unique across the draft.
consequence: Referenced by clue.nodeId and fact.lockedUntil; duplicates/invalid ids block validation
related: constraints.unique_ids, fields.arc.clue.nodeId, fields.world.fact.lockedUntil

## ord
stage: arcs
scope: arcs/{dir}/arc.json nodes[]
summary: Node order number; positive and unique within the arc; runtime advances by ascending ord.
limit: Positive integer, unique in the arc
consequence: Node progression, lockedUntil and clue unlock use ord position; duplicates/non-positive block validation
related: pipeline.node_advance

## scene
stage: arcs
scope: arcs/{dir}/arc.json nodes[]
summary: Node scene description injected into narrative context for the current scene.
limit: Non-empty
consequence: Empty blocks validation; shapes model understanding of the current scene

## options
stage: arcs
scope: arcs/{dir}/arc.json nodes[]
summary: Action options for this node (at least 1; 4 talk/investigate/push/risk recommended).
limit: Array, at least 1 item
consequence: Option text is presented to the player; kind must be talk/investigate/push/risk; open actions can still be attempted
related: fields.arc.option.kind, fields.arc.option.text

## goal
stage: arcs
scope: arcs/{dir}/arc.json nodes[]
summary: Node goal description guiding characters/narration.
consequence: Injected into narrative context; does not trigger advance itself

## advanceAnyFlags
stage: arcs
scope: arcs/{dir}/arc.json nodes[]
summary: Advance condition: node auto-advances when any listed flag is true.
limit: Array of flag names
consequence: Checked against save flags each turn; hit advances to next node; data-driven so progression does not depend on model writing advance
related: pipeline.node_advance, fields.world.reactionEffects.flags

## advanceOnLocation
stage: arcs
scope: arcs/{dir}/arc.json nodes[]
summary: Advance condition: auto-advances when current location text/id matches a token (or descendant region).
limit: Array of location names/ids/substrings
consequence: Runtime matches with region hierarchy; good for arrive-at-place progression
related: pipeline.node_advance, constraints.region_hierarchy

## advanceAnyKeywords
stage: arcs
scope: arcs/{dir}/arc.json nodes[]
summary: Advance condition: auto-advances when this turn's evidence (narration/facts/events) contains any keyword.
limit: Array of keywords
consequence: Matching skips negated occurrences in the same clause; overly broad keywords advance too early; a node without any advance condition warns node_advance_missing
related: pipeline.node_advance, rules.evidence_rules
