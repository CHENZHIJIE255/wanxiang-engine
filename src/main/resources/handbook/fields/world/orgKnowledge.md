# world.orgKnowledge

## orgId
stage: world_skeleton
required: true
scope: world/world.json orgKnowledge[]
summary_zh: 掌握该知识的派系 ID，必须存在。
summary_en: Faction id holding this knowledge; must exist.
consequence_zh: 未知派系阻断校验；知识只发给该派系满足 clearance 的成员
consequence_en: Unknown faction blocks validation; knowledge only reaches eligible members of this faction
related: fields.world.orgKnowledge.minClearance
error: unknown_org_reference

## factId
stage: world_skeleton
required: true
scope: world/world.json orgKnowledge[]
summary_zh: 指向 world.facts 的条目 ID；其正文就是成员看到的知识。
summary_en: World fact id in world.facts whose text is shown as org knowledge.
consequence_zh: 未知事实阻断校验；只有权限达标的成员会在角色视野看到该事实文本
consequence_en: Unknown fact blocks validation; only eligible members see that fact text in their character view
related: fields.world.fact.id, fields.world.fact.text, pipeline.membership_knowledge
error: unknown_fact_reference

## minClearance
stage: world_skeleton
required: false
scope: world/world.json orgKnowledge[]
summary_zh: 查看该知识所需的最低成员权限，默认 1。
summary_en: Minimum clearance required to know this fact, default 1.
consequence_zh: 与 membership.clearance 比较：达标即进入角色组织知识，否则隐藏
consequence_en: Compared with membership.clearance: meeting it exposes the fact; otherwise hidden
related: fields.world.membership.clearance, constraints.membership_knowledge

## source
stage: world_skeleton
required: false
scope: world/world.json orgKnowledge[]
summary_zh: 组织获知该事实的来源/渠道说明。
summary_en: How the organization learned this fact.
consequence_zh: 背景资料，用于对话一致性，不单独触发效果
consequence_en: Reference detail for consistent roleplay; no standalone effect

## confidence
stage: world_skeleton
required: false
scope: world/world.json orgKnowledge[]
summary_zh: 组织对该事实的确信度（0–1），默认 0.8。
summary_en: Organization confidence in this fact (0-1), default 0.8.
limit_zh: 建议 0–1
limit_en: Should be 0-1
consequence_zh: 当前只作设定说明，不改变知识是否可见
consequence_en: Descriptive only; does not change knowledge visibility
