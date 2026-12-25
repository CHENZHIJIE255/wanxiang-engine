## actorId
stage: world_skeleton
scope: world/world.json memberships[]
summary: Member character id; must reference an existing character.
consequence: Determines who receives faction org knowledge; unknown id reports unknown_member
related: fields.world.membership.orgId, constraints.membership_knowledge

## orgId
stage: world_skeleton
scope: world/world.json memberships[]
summary: Faction id; must reference an existing faction.
consequence: With clearance determines visible orgKnowledge; unknown faction reports unknown_membership_faction
related: fields.world.membership.clearance, fields.world.orgKnowledge.minClearance

## role
stage: world_skeleton
scope: world/world.json memberships[]
summary: Role or title inside the faction.
consequence: Informational for character/world context; no direct numeric effect

## clearance
stage: world_skeleton
scope: world/world.json memberships[]
summary: Member clearance level, default 1; compared with orgKnowledge.minClearance.
consequence: Character sees only org knowledge with minClearance ≤ their clearance
related: fields.world.orgKnowledge.minClearance, pipeline.membership_knowledge

## sinceDay
stage: world_skeleton
scope: world/world.json memberships[]
summary: World day the character joined the faction, default 1.
consequence: Reference data only; no automatic join/leave logic at runtime
