## id
stage: world_skeleton
scope: world/world.json anchors[]
summary: Unique anchor id (an_ prefix recommended).
consequence: Recorded in runtime anchorsFired to prevent re-firing; missing/duplicate blocks validation
related: pipeline.anchors, constraints.anchors_structure

## day
stage: world_skeleton
scope: world/world.json anchors[]
summary: Day the anchor fires (world day), default 1.
limit: ≥1
consequence: Together with hour/minute sets due time; fires once when runtime clock reaches or passes it

## hour
stage: world_skeleton
scope: world/world.json anchors[]
summary: Hour the anchor fires (0-23), default 0.
limit: 0–23
consequence: With day/minute defines the due time

## minute
stage: world_skeleton
scope: world/world.json anchors[]
summary: Minute the anchor fires (0-59), default 0.
limit: 0–59
consequence: Precisely aligns the due time

## event
stage: world_skeleton
scope: world/world.json anchors[]
summary: Event description recorded and injected into the next turn fact context when due.
consequence: Visible per visible/witnessedBy; missing/overlong blocks validation
related: fields.world.anchor.visible, fields.world.anchor.witnessedBy, pipeline.anchors

## missEffect
stage: world_skeleton
scope: world/world.json anchors[]
summary: Missed/failure hint appended to the anchor notice for the GM.
consequence: Context hint only; does not change flags/state automatically—put real state changes in effects
related: fields.world.anchor.effects

## visible
stage: world_skeleton
scope: world/world.json anchors[]
summary: Whether the event is visible to the player, default true; false hides player push but still applies effects.
consequence: When true the protagonist is a default witness; when false protagonist is removed from witnesses
related: fields.world.anchor.witnessedBy, pipeline.anchors

## witnessedBy
stage: world_skeleton
scope: world/world.json anchors[]
summary: Character names or ids who witness the event; protagonist included by default when visible=true.
limit: Use existing character ids or names
consequence: Determines who gets a witness event record; when visible=false the protagonist is removed even if listed
related: fields.world.anchor.visible, pipeline.anchors

## notice
stage: world_skeleton
scope: world/world.json anchors[]
summary: Optional extra reminder appended to the anchor notice for the GM.
consequence: GM/fact-context hint only; not the player-facing event text

## effects
stage: world_skeleton
scope: world/world.json anchors[]
summary: Effects applied automatically by the engine when the anchor fires.
consequence: Applied automatically when due regardless of model choice; flags/facts/affinity/intents/items may each hold multiple entries
related: fields.world.anchorEffects.flags, fields.world.anchorEffects.affinity, pipeline.anchors, constraints.anchors_structure
