## flags
stage: world_skeleton
scope: world/world.json anchors[].effects
summary: Flags set when the anchor fires: key=flag name, value=boolean; multiple entries allowed.
limit: map(string, boolean); keys must be non-empty
consequence: Written to save flags when due, used by node advance, reactions and ending rules
related: fields.world.reactionEffects.flags, fields.arc.endingRule.flag, pipeline.anchors

## facts
stage: world_skeleton
scope: world/world.json anchors[].effects
summary: Fact texts added to the game's dynamic durable facts when the anchor fires.
limit: Array of strings; multiple entries allowed
consequence: Added to session facts (subject to dedupe/cap rules) and later context
related: pipeline.anchors

## affinity
stage: world_skeleton
scope: world/world.json anchors[].effects
summary: NPC affinity adjustments when the anchor fires: key=character name/id, value=delta; multiple entries allowed.
limit: map(string, number); keys should be existing character names or ids
consequence: Runtime resolves each key to an actor and stores an attitude record; unknown actors are skipped
related: fields.world.reactionEffects.affinity, pipeline.anchors

## intents
stage: world_skeleton
scope: world/world.json anchors[].effects
summary: NPC intents/tasks started when the anchor fires; each item is an IntentDef.
limit: Array; multiple entries allowed
consequence: Advanced by WorldIntentService per minutesPerStep/hoursPerStep with off-screen events
related: fields.world.intent.owner, fields.world.intent.goal, fields.world.intent.steps

## items
stage: world_skeleton
scope: world/world.json anchors[].effects
summary: Item additions/removals for the protagonist inventory when the anchor fires; each item is an ItemEffectDef.
limit: Array; multiple entries allowed
consequence: Positive count adds/stacks, negative deducts and removes at zero; affects protagonist only
related: fields.world.itemEffect.name, fields.world.itemEffect.count, pipeline.items_inventory
