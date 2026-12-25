# world

## regions
stage: world_skeleton
required: false
scope: world/world.json
summary_zh: 旧式内联地区数组；world/world.json 中禁止出现，每个地区写 world/regions/<id>.json。
summary_en: Legacy inline region array; forbidden in world/world.json. Write each region in world/regions/<id>.json.
limit_zh: world/world.json 中禁止内联数组
limit_en: Inline array forbidden in world/world.json
consequence_zh: 出现该键即报 inline_regions_unsupported（空数组也会被拒绝）
consequence_en: Presence triggers inline_regions_unsupported; even an empty array is rejected
related: constraints.world_split_files, fields.world.region.id
error: inline_regions_unsupported

## factions
stage: world_skeleton
required: false
scope: world/world.json
summary_zh: 旧式内联派系数组；world/world.json 中禁止出现，每个派系写 world/factions/<id>.json。
summary_en: Legacy inline faction array; forbidden in world/world.json. Write each faction in world/factions/<id>.json.
limit_zh: world/world.json 中禁止内联数组
limit_en: Inline array forbidden in world/world.json
consequence_zh: 出现该键即报 inline_factions_unsupported（空数组也会被拒绝）
consequence_en: Presence triggers inline_factions_unsupported; even an empty array is rejected
related: constraints.world_split_files, fields.world.faction.id
error: inline_factions_unsupported

## memberships
stage: world_skeleton
required: false
scope: world/world.json
summary_zh: 角色与派系的成员关系数组（actorId/orgId/role/clearance/sinceDay）。
summary_en: Character-to-faction memberships (actorId/orgId/role/clearance/sinceDay).
consequence_zh: 运行时按成员 clearance 开放该派系 orgKnowledge；也用于派系/图鉴归属
consequence_en: At runtime unlocks faction orgKnowledge by member clearance; also drives faction/codex membership
related: fields.world.membership.actorId, constraints.membership_knowledge, pipeline.membership_knowledge
error: unknown_member, unknown_membership_faction

## orgKnowledge
stage: world_skeleton
required: false
scope: world/world.json
summary_zh: 组织掌握的长期事实与最低查看权限数组。
summary_en: Facts known by organizations and the minimum clearance needed to view each.
consequence_zh: 成员 clearance ≥ minClearance 时对应事实进入该角色组织知识视图；不是公开常识
consequence_en: A member with clearance ≥ minClearance sees the referenced fact in their org-knowledge view; not public knowledge
related: fields.world.orgKnowledge.minClearance, constraints.membership_knowledge
error: unknown_org_reference, unknown_fact_reference

## facts
stage: world_skeleton
required: false
scope: world/world.json
summary_zh: 长期世界真相/规则/地点知识数组；可用 lockedUntil + keywords 做剧情锁。
summary_en: Durable world truths/rules/places; can be gated by lockedUntil + keywords.
consequence_zh: 运行时作为世界事实影响 GM 与角色知识；空数组给 world_facts_empty 警告；锁定事实在解锁前受关键词硬拦截
consequence_en: Informs GM and character knowledge; empty list warns world_facts_empty; locked facts are guarded by keywords before unlock
related: fields.world.fact.lockedUntil, pipeline.locked_facts, rules.narrative_guard
error: world_facts_empty, world_fact_missing_id, duplicate_world_fact

## anchors
stage: world_skeleton
required: false
scope: world/world.json
summary_zh: 固定时间触发的世界事件数组（day/hour/minute/event + 可选 effects/witnessedBy/visible）。
summary_en: Timed world events fired at day/hour/minute with event text and optional effects/witnesses/visibility.
consequence_zh: 运行时钟到点时只触发一次：写入事件、应用 effects 并注入后续事实上下文；不要写运行时字段
consequence_en: Fires once when the runtime clock reaches the time: records an event, applies effects and injects a fact-context notice; never add runtime fields here
related: fields.world.anchor.event, fields.world.anchor.effects, pipeline.anchors, constraints.anchors_structure
error: anchor_missing_id, duplicate_anchor, anchor_invalid_day, anchor_invalid_hour, anchor_invalid_minute, anchor_missing_event, anchor_event_too_long

## reactions
stage: world_skeleton
required: false
scope: world/world.json
summary_zh: 事件反应规则数组：本回合 newEvents 匹配 when 时由引擎应用 effects。
summary_en: Event reaction rules: engine applies effects when this turn's newEvents match when.
consequence_zh: 默认 once=true 只触发一次；匹配来源是本回合 newEvents 的 summary 文本与当前 flags，不扫描整段叙事
consequence_en: Once=true by default so a rule fires once; matches this turn's newEvents summary text and current flags, not full narration
related: fields.world.reaction.when, fields.world.reaction.effects, pipeline.reactions, constraints.reaction_structure

## docs
stage: world_docs
required: false
scope: world/world.json
summary_zh: 世界文档索引：overview 与地区/派系/物品文档路径映射。
summary_en: World document index: overview and region/faction/item document path maps.
consequence_zh: 运行时按地区/派系注入对应文档，物品文档供主角物品栏图鉴显示；路径必须存在且不越界
consequence_en: Docs are injected by region/faction at runtime and item docs render in the protagonist codex; paths must exist inside draft root
related: fields.world.docs.world, constraints.world_docs
error: world_doc_missing, missing_file, path_escape, unknown_doc_region, unknown_doc_faction, empty_doc_item_key
