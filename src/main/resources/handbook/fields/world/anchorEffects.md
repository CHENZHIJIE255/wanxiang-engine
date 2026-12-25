# world.anchorEffects

## flags
stage: world_skeleton
required: false
scope: world/world.json anchors[].effects
summary_zh: 锚点触发时设置的 flag 集合：key=flag 名，value=布尔值，可多项。
summary_en: Flags set when the anchor fires: key=flag name, value=boolean; multiple entries allowed.
limit_zh: map<string,boolean>；key 不能为空
limit_en: map<string,boolean>; keys must be non-empty
consequence_zh: 到点写入存档 flags，供节点推进、反应与结局规则判定
consequence_en: Written to save flags when due, used by node advance, reactions and ending rules
related: fields.world.reactionEffects.flags, fields.arc.endingRule.flag, pipeline.anchors

## facts
stage: world_skeleton
required: false
scope: world/world.json anchors[].effects
summary_zh: 锚点触发时追加到本局动态设定/长期事实的文本列表。
summary_en: Fact texts added to the game's dynamic durable facts when the anchor fires.
limit_zh: 字符串数组，可多项
limit_en: Array of strings; multiple entries allowed
consequence_zh: 进入本局 facts（受动态事实去重/容量规则约束）并影响后续上下文
consequence_en: Added to session facts (subject to dedupe/cap rules) and later context
related: pipeline.anchors

## affinity
stage: world_skeleton
required: false
scope: world/world.json anchors[].effects
summary_zh: 锚点触发时调整的 NPC 好感映射：key=角色名或 id，value=数值增减，可多项。
summary_en: NPC affinity adjustments when the anchor fires: key=character name/id, value=delta; multiple entries allowed.
limit_zh: map<string,number>；key 用已有角色名或 id
limit_en: map<string,number>; keys should be existing character names or ids
consequence_zh: 运行时按 key 查角色并写入态度记录；未知角色会被跳过
consequence_en: Runtime resolves each key to an actor and stores an attitude record; unknown actors are skipped
related: fields.world.reactionEffects.affinity, pipeline.anchors

## intents
stage: world_skeleton
required: false
scope: world/world.json anchors[].effects
summary_zh: 锚点触发时启动的 NPC 意图/差事列表；每项属于 IntentDef。
summary_en: NPC intents/tasks started when the anchor fires; each item is an IntentDef.
limit_zh: 数组，可多项
limit_en: Array; multiple entries allowed
consequence_zh: 由 WorldIntentService 按 minutesPerStep/hoursPerStep 推进并生成幕后事件
consequence_en: Advanced by WorldIntentService per minutesPerStep/hoursPerStep with off-screen events
related: fields.world.intent.owner, fields.world.intent.goal, fields.world.intent.steps

## items
stage: world_skeleton
required: false
scope: world/world.json anchors[].effects
summary_zh: 锚点触发时对主角物品栏的物品增减列表；每项属于 ItemEffectDef。
summary_en: Item additions/removals for the protagonist inventory when the anchor fires; each item is an ItemEffectDef.
limit_zh: 数组，可多项
limit_en: Array; multiple entries allowed
consequence_zh: 正数 count 添加/叠加，负数扣减，扣到 0 移除；只作用于主角
consequence_en: Positive count adds/stacks, negative deducts and removes at zero; affects protagonist only
related: fields.world.itemEffect.name, fields.world.itemEffect.count, pipeline.items_inventory
