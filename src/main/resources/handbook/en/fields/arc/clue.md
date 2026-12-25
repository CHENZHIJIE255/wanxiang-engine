## id
stage: arcs
scope: arcs/{dir}/arc.json clues[]
summary: Unique clue id (cl_ prefix recommended), unique across the draft.
consequence: Persistent id for unlocked clue views; duplicates/invalid ids block validation
related: pipeline.clue_unlock, constraints.unique_ids

## nodeId
stage: arcs
scope: arcs/{dir}/arc.json clues[]
summary: Owning node id; must exist in the same arc.
consequence: Unlocks when the player reaches this node; unknown/cross-arc node blocks validation
related: fields.arc.node.id, pipeline.clue_unlock

## content
stage: arcs
scope: arcs/{dir}/arc.json clues[]
summary: Clue content (player-visible, concise and traceable).
consequence: Enters player clues/context after unlock; missing/overlong blocks validation
