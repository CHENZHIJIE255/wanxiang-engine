## orgId
stage: world_skeleton
scope: world/world.json orgKnowledge[]
summary: 掌握该知识的派系 ID，必须存在。
consequence: 未知派系阻断校验；知识只发给该派系满足 clearance 的成员
related: fields.world.orgKnowledge.minClearance

## factId
stage: world_skeleton
scope: world/world.json orgKnowledge[]
summary: 指向 world.facts 的条目 ID；其正文就是成员看到的知识。
consequence: 未知事实阻断校验；只有权限达标的成员会在角色视野看到该事实文本
related: fields.world.fact.id, fields.world.fact.text, pipeline.membership_knowledge

## minClearance
stage: world_skeleton
scope: world/world.json orgKnowledge[]
summary: 查看该知识所需的最低成员权限，默认 1。
consequence: 与 membership.clearance 比较：达标即进入角色组织知识，否则隐藏
related: fields.world.membership.clearance, constraints.membership_knowledge

## source
stage: world_skeleton
scope: world/world.json orgKnowledge[]
summary: 组织获知该事实的来源/渠道说明。
consequence: 背景资料，用于对话一致性，不单独触发效果

## confidence
stage: world_skeleton
scope: world/world.json orgKnowledge[]
summary: 组织对该事实的确信度（0–1），默认 0.8。
limit: 建议 0–1
consequence: 当前只作设定说明，不改变知识是否可见
