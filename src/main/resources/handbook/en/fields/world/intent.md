## owner
stage: world_skeleton
scope: world/world.json anchors[].effects.intents[] or reactions[].effects.intents[]
summary: Character name or id that owns the intent; ignored at runtime if not found.
limit: Prefer an existing character id or name
consequence: Intent events are attributed to the owner; owner must resolve in actor lookup

## goal
stage: world_skeleton
scope: world/world.json anchors[].effects.intents[] or reactions[].effects.intents[]
summary: Goal description for the intent; blank goals are ignored at runtime.
consequence: Used in context notices and intent_updates matching

## steps
stage: world_skeleton
scope: world/world.json anchors[].effects.intents[] or reactions[].effects.intents[]
summary: Intent step descriptions; when empty runtime uses goal as the only step.
limit: Array of strings; runtime keeps at most 6 steps
consequence: Each step emits events/notices as time advances
related: fields.world.intent.hoursPerStep, fields.world.intent.minutesPerStep

## hoursPerStep
stage: world_skeleton
scope: world/world.json anchors[].effects.intents[] or reactions[].effects.intents[]
summary: Game hours per step; alternative to minutesPerStep, defaults to 1 hour per step.
limit: Positive number
consequence: Runtime converts to minutes and clamps to 5-1440 per step

## minutesPerStep
stage: world_skeleton
scope: world/world.json anchors[].effects.intents[] or reactions[].effects.intents[]
summary: Game minutes per step; takes precedence over hoursPerStep.
limit: Positive number
consequence: Runtime clamps to 5-1440 minutes per step
