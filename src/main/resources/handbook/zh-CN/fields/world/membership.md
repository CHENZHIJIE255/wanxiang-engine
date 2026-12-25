## actorId
stage: world_skeleton
scope: world/world.json memberships[]
summary: 成员角色 ID，必须指向已有角色。
consequence: 决定谁获得该派系组织知识；未知角色报 unknown_member
related: fields.world.membership.orgId, constraints.membership_knowledge

## orgId
stage: world_skeleton
scope: world/world.json memberships[]
summary: 所属派系 ID，必须指向已有派系。
consequence: 与 clearance 联合决定可见 orgKnowledge；未知派系报 unknown_membership_faction
related: fields.world.membership.clearance, fields.world.orgKnowledge.minClearance

## role
stage: world_skeleton
scope: world/world.json memberships[]
summary: 角色在该派系内的身份/职位描述。
consequence: 作为身份资料进入角色/世界上下文，不直接触发数值效果

## clearance
stage: world_skeleton
scope: world/world.json memberships[]
summary: 成员权限等级，默认 1；与 orgKnowledge.minClearance 比较。
consequence: 角色只能看到 minClearance ≤ 自身 clearance 的组织知识
related: fields.world.orgKnowledge.minClearance, pipeline.membership_knowledge

## sinceDay
stage: world_skeleton
scope: world/world.json memberships[]
summary: 加入派系的日期（世界日），默认 1。
consequence: 背景资料；运行时不做自动入会/退会判定
