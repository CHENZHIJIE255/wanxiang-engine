## orgId
stage: world_skeleton
scope: world/world.json orgKnowledge[]
summary: Faction id holding this knowledge; must exist.
consequence: Unknown faction blocks validation; knowledge only reaches eligible members of this faction
related: fields.world.orgKnowledge.minClearance

## factId
stage: world_skeleton
scope: world/world.json orgKnowledge[]
summary: World fact id in world.facts whose text is shown as org knowledge.
consequence: Unknown fact blocks validation; only eligible members see that fact text in their character view
related: fields.world.fact.id, fields.world.fact.text, pipeline.membership_knowledge

## minClearance
stage: world_skeleton
scope: world/world.json orgKnowledge[]
summary: Minimum clearance required to know this fact, default 1.
consequence: Compared with membership.clearance: meeting it exposes the fact; otherwise hidden
related: fields.world.membership.clearance, constraints.membership_knowledge

## source
stage: world_skeleton
scope: world/world.json orgKnowledge[]
summary: How the organization learned this fact.
consequence: Reference detail for consistent roleplay; no standalone effect

## confidence
stage: world_skeleton
scope: world/world.json orgKnowledge[]
summary: Organization confidence in this fact (0-1), default 0.8.
limit: Should be 0-1
consequence: Descriptive only; does not change knowledge visibility
