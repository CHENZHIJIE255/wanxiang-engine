## regions
stage: world_skeleton
scope: world/world.json
summary: 旧式内联地区数组；world/world.json 中禁止出现，每个地区写 world/regions/{id}.json。
limit: world/world.json 中禁止内联数组
consequence: 出现该键即报 inline_regions_unsupported（空数组也会被拒绝）
related: constraints.world_split_files, fields.world.region.id

## factions
stage: world_skeleton
scope: world/world.json
summary: 旧式内联派系数组；world/world.json 中禁止出现，每个派系写 world/factions/{id}.json。
limit: world/world.json 中禁止内联数组
consequence: 出现该键即报 inline_factions_unsupported（空数组也会被拒绝）
related: constraints.world_split_files, fields.world.faction.id

## memberships
stage: world_skeleton
scope: world/world.json
summary: 角色与派系的成员关系数组（actorId/orgId/role/clearance/sinceDay）。
consequence: 运行时按成员 clearance 开放该派系 orgKnowledge；也用于派系/图鉴归属
related: fields.world.membership.actorId, constraints.membership_knowledge, pipeline.membership_knowledge

## orgKnowledge
stage: world_skeleton
scope: world/world.json
summary: 组织掌握的长期事实与最低查看权限数组。
consequence: 成员 clearance ≥ minClearance 时对应事实进入该角色组织知识视图；不是公开常识
related: fields.world.orgKnowledge.minClearance, constraints.membership_knowledge

## facts
stage: world_skeleton
scope: world/world.json
summary: 长期世界真相/规则/地点知识数组；可用 lockedUntil + keywords 做剧情锁。
consequence: 运行时作为世界事实影响 GM 与角色知识；空数组给 world_facts_empty 警告；锁定事实在解锁前受关键词硬拦截
related: fields.world.fact.lockedUntil, pipeline.locked_facts, rules.narrative_guard

## anchors
stage: world_skeleton
scope: world/world.json
summary: 固定时间触发的世界事件数组（day/hour/minute/event + 可选 effects/witnessedBy/visible）。
consequence: 运行时钟到点时只触发一次：写入事件、应用 effects 并注入后续事实上下文；不要写运行时字段
related: fields.world.anchor.event, fields.world.anchor.effects, pipeline.anchors, constraints.anchors_structure

## reactions
stage: world_skeleton
scope: world/world.json
summary: 事件反应规则数组：本回合 newEvents 匹配 when 时由引擎应用 effects。
consequence: 默认 once=true 只触发一次；匹配来源是本回合 newEvents 的 summary 文本与当前 flags，不扫描整段叙事
related: fields.world.reaction.when, fields.world.reaction.effects, pipeline.reactions, constraints.reaction_structure

## docs
stage: world_docs
scope: world/world.json
summary: 世界文档索引：overview 与地区/派系/物品文档路径映射。
consequence: 运行时按地区/派系注入对应文档，物品文档供主角物品栏图鉴显示；路径必须存在且不越界
related: fields.world.docs.world, constraints.world_docs
