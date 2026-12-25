## flags
stage: world_skeleton
scope: world/world.json anchors[].effects
summary: 锚点触发时设置的 flag 集合：key=flag 名，value=布尔值，可多项。
limit: map(string, boolean)；key 不能为空
consequence: 到点写入存档 flags，供节点推进、反应与结局规则判定
related: fields.world.reactionEffects.flags, fields.arc.endingRule.flag, pipeline.anchors

## facts
stage: world_skeleton
scope: world/world.json anchors[].effects
summary: 锚点触发时追加到本局动态设定/长期事实的文本列表。
limit: 字符串数组，可多项
consequence: 进入本局 facts（受动态事实去重/容量规则约束）并影响后续上下文
related: pipeline.anchors

## affinity
stage: world_skeleton
scope: world/world.json anchors[].effects
summary: 锚点触发时调整的 NPC 好感映射：key=角色名或 id，value=数值增减，可多项。
limit: map(string, number)；key 用已有角色名或 id
consequence: 运行时按 key 查角色并写入态度记录；未知角色会被跳过
related: fields.world.reactionEffects.affinity, pipeline.anchors

## intents
stage: world_skeleton
scope: world/world.json anchors[].effects
summary: 锚点触发时启动的 NPC 意图/差事列表；每项属于 IntentDef。
limit: 数组，可多项
consequence: 由 WorldIntentService 按 minutesPerStep/hoursPerStep 推进并生成幕后事件
related: fields.world.intent.owner, fields.world.intent.goal, fields.world.intent.steps

## items
stage: world_skeleton
scope: world/world.json anchors[].effects
summary: 锚点触发时对主角物品栏的物品增减列表；每项属于 ItemEffectDef。
limit: 数组，可多项
consequence: 正数 count 添加/叠加，负数扣减，扣到 0 移除；只作用于主角
related: fields.world.itemEffect.name, fields.world.itemEffect.count, pipeline.items_inventory
