## regions
stage: world_skeleton
scope: world/world.json
summary: Legacy inline region array; forbidden in world/world.json. Write each region in world/regions/{id}.json.
limit: Inline array forbidden in world/world.json
consequence: Presence triggers inline_regions_unsupported; even an empty array is rejected
related: constraints.world_split_files, fields.world.region.id

## factions
stage: world_skeleton
scope: world/world.json
summary: Legacy inline faction array; forbidden in world/world.json. Write each faction in world/factions/{id}.json.
limit: Inline array forbidden in world/world.json
consequence: Presence triggers inline_factions_unsupported; even an empty array is rejected
related: constraints.world_split_files, fields.world.faction.id

## memberships
stage: world_skeleton
scope: world/world.json
summary: Character-to-faction memberships (actorId/orgId/role/clearance/sinceDay).
consequence: At runtime unlocks faction orgKnowledge by member clearance; also drives faction/codex membership
related: fields.world.membership.actorId, constraints.membership_knowledge, pipeline.membership_knowledge

## orgKnowledge
stage: world_skeleton
scope: world/world.json
summary: Facts known by organizations and the minimum clearance needed to view each.
consequence: A member with clearance ≥ minClearance sees the referenced fact in their org-knowledge view; not public knowledge
related: fields.world.orgKnowledge.minClearance, constraints.membership_knowledge

## facts
stage: world_skeleton
scope: world/world.json
summary: Durable world truths/rules/places; can be gated by lockedUntil + keywords.
consequence: Informs GM and character knowledge; empty list warns world_facts_empty; locked facts are guarded by keywords before unlock
related: fields.world.fact.lockedUntil, pipeline.locked_facts, rules.narrative_guard

## anchors
stage: world_skeleton
scope: world/world.json
summary: Timed world events fired at day/hour/minute with event text and optional effects/witnesses/visibility.
consequence: Fires once when the runtime clock reaches the time: records an event, applies effects and injects a fact-context notice; never add runtime fields here
related: fields.world.anchor.event, fields.world.anchor.effects, pipeline.anchors, constraints.anchors_structure

## reactions
stage: world_skeleton
scope: world/world.json
summary: Event reaction rules: engine applies effects when this turn's newEvents match when.
consequence: Once=true by default so a rule fires once; matches this turn's newEvents summary text and current flags, not full narration
related: fields.world.reaction.when, fields.world.reaction.effects, pipeline.reactions, constraints.reaction_structure

## docs
stage: world_docs
scope: world/world.json
summary: World document index: overview and region/faction/item document path maps.
consequence: Docs are injected by region/faction at runtime and item docs render in the protagonist codex; paths must exist inside draft root
related: fields.world.docs.world, constraints.world_docs
