# world.membership

## actorId
stage: world_skeleton
required: true
scope: world/world.json memberships[]
summary_zh: 成员角色 ID，必须指向已有角色。
summary_en: Member character id; must reference an existing character.
consequence_zh: 决定谁获得该派系组织知识；未知角色报 unknown_member
consequence_en: Determines who receives faction org knowledge; unknown id reports unknown_member
related: fields.world.membership.orgId, constraints.membership_knowledge
error: unknown_member

## orgId
stage: world_skeleton
required: true
scope: world/world.json memberships[]
summary_zh: 所属派系 ID，必须指向已有派系。
summary_en: Faction id; must reference an existing faction.
consequence_zh: 与 clearance 联合决定可见 orgKnowledge；未知派系报 unknown_membership_faction
consequence_en: With clearance determines visible orgKnowledge; unknown faction reports unknown_membership_faction
related: fields.world.membership.clearance, fields.world.orgKnowledge.minClearance
error: unknown_membership_faction

## role
stage: world_skeleton
required: false
scope: world/world.json memberships[]
summary_zh: 角色在该派系内的身份/职位描述。
summary_en: Role or title inside the faction.
consequence_zh: 作为身份资料进入角色/世界上下文，不直接触发数值效果
consequence_en: Informational for character/world context; no direct numeric effect

## clearance
stage: world_skeleton
required: false
scope: world/world.json memberships[]
summary_zh: 成员权限等级，默认 1；与 orgKnowledge.minClearance 比较。
summary_en: Member clearance level, default 1; compared with orgKnowledge.minClearance.
consequence_zh: 角色只能看到 minClearance ≤ 自身 clearance 的组织知识
consequence_en: Character sees only org knowledge with minClearance ≤ their clearance
related: fields.world.orgKnowledge.minClearance, pipeline.membership_knowledge

## sinceDay
stage: world_skeleton
required: false
scope: world/world.json memberships[]
summary_zh: 加入派系的日期（世界日），默认 1。
summary_en: World day the character joined the faction, default 1.
consequence_zh: 背景资料；运行时不做自动入会/退会判定
consequence_en: Reference data only; no automatic join/leave logic at runtime
