## id
stage: world_skeleton
scope: world/regions/{id}.json
summary: Unique region id (r_ prefix recommended), unique across region/faction/character actor ids.
consequence: Referenced by entry.location, docs.regions, character regionId and parentId; duplicates/invalid ids block validation
related: fields.world.region.parentId, constraints.unique_ids, constraints.world_split_files

## name
stage: world_skeleton
scope: world/regions/{id}.json
summary: Region display name used for location-text matching and hierarchy display.
consequence: Runtime matches location text by deepest/longest name; empty/overlong blocks validation; avoid overlapping names
related: constraints.region_hierarchy

## parentId
stage: world_skeleton
scope: world/regions/{id}.json
summary: Optional parent region id for hierarchy (country → city → district).
limit: Must reference another existing region; no self-reference or cycles
consequence: Matching a child also includes ancestor lore in context and codex; bad parent/cycle blocks validation
related: fields.scenario.entry.location, constraints.region_hierarchy

## currency
stage: world_skeleton
scope: world/regions/{id}.json
summary: Optional local currency name for narration and codex hints; no exchange rates or wallet.
consequence: Background hint only; actual money is a normal stackable item whose name should match
related: rules.currency_items

## commonKnowledge
stage: world_skeleton
scope: world/regions/{id}.json
summary: Facts locals know (customs, prices, rules, rumors, geography, dangers); 3-5 entries recommended.
limit: Array of strings
consequence: Injected into local context and region codex for players/characters; empty warns region_common_knowledge_missing
related: constraints.common_knowledge
