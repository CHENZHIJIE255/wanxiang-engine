## flags
stage: world_skeleton
scope: world/world.json reactions[].effects
summary: Flags to set: key=flag name, value=boolean; multiple entries allowed.
limit: map(string, boolean); keys non-empty
consequence: Written to save flags when the reaction fires
related: fields.world.anchorEffects.flags, fields.world.reactionEffects.notice

## facts
stage: world_skeleton
scope: world/world.json reactions[].effects
summary: Fact texts appended to session dynamic facts.
limit: Array of strings; multiple entries allowed
consequence: Subject to dynamic fact dedupe/cap rules

## affinity
stage: world_skeleton
scope: world/world.json reactions[].effects
summary: NPC affinity adjustments: key=character name/id, value=delta; multiple entries allowed.
limit: map(string, number); use existing character names or ids
consequence: Resolves actors by key and records attitude; unknown actors skipped
related: fields.world.anchorEffects.affinity

## intents
stage: world_skeleton
scope: world/world.json reactions[].effects
summary: NPC intents/tasks started when triggered.
limit: Array; multiple entries allowed
consequence: Registered as runtime intents and advanced over time
related: fields.world.intent.owner, fields.world.intent.goal

## items
stage: world_skeleton
scope: world/world.json reactions[].effects
summary: Protagonist inventory deltas applied when triggered.
limit: Array; multiple entries allowed
consequence: Affects protagonist inventory only
related: fields.world.itemEffect.name, pipeline.items_inventory

## notice
stage: world_skeleton
scope: world/world.json reactions[].effects
summary: Internal GM notice appended to reactionNotices when triggered.
consequence: Injected into fact-layer context as a reminder, not a player event; does not change state itself
related: fields.world.reactionEffects.flags
