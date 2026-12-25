## id
stage: world_skeleton
scope: world/factions/{id}.json
summary: Unique faction id (f_ prefix recommended), unique across region/faction/character actor ids.
consequence: Referenced by memberships.orgId, orgKnowledge.orgId and docs.factions; duplicates/invalid ids block validation
related: constraints.unique_ids, constraints.world_split_files

## name
stage: world_skeleton
scope: world/factions/{id}.json
summary: Faction display name for codex and narration.
consequence: Empty/overlong blocks validation; duplicate names make references ambiguous

## commonKnowledge
stage: world_skeleton
scope: world/factions/{id}.json
summary: Facts insiders or the public know about the faction; 3-5 entries recommended.
limit: Array of strings
consequence: Enters context/codex as public faction knowledge; empty warns faction_common_knowledge_missing
related: constraints.common_knowledge
