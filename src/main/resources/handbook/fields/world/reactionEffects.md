# world.reactionEffects

## flags
stage: world_skeleton
required: false
scope: world/world.json reactions[].effects
summary_zh: 设置 flag 映射：key=flag 名，value=布尔值，可多项。
summary_en: Flags to set: key=flag name, value=boolean; multiple entries allowed.
limit_zh: map<string,boolean>；key 非空
limit_en: map<string,boolean>; keys non-empty
consequence_zh: 写入存档 flags；反应触发时生效
consequence_en: Written to save flags when the reaction fires
related: fields.world.anchorEffects.flags, fields.world.reactionEffects.notice

## facts
stage: world_skeleton
required: false
scope: world/world.json reactions[].effects
summary_zh: 追加到本局动态事实的文本列表。
summary_en: Fact texts appended to session dynamic facts.
limit_zh: 字符串数组，可多项
limit_en: Array of strings; multiple entries allowed
consequence_zh: 受动态事实去重/上限约束
consequence_en: Subject to dynamic fact dedupe/cap rules

## affinity
stage: world_skeleton
required: false
scope: world/world.json reactions[].effects
summary_zh: NPC 好感调整映射：key=角色名或 id，value=数值增减，可多项。
summary_en: NPC affinity adjustments: key=character name/id, value=delta; multiple entries allowed.
limit_zh: map<string,number>；key 用已有角色名或 id
limit_en: map<string,number>; use existing character names or ids
consequence_zh: 按 key 查角色写态度记录；未知角色跳过
consequence_en: Resolves actors by key and records attitude; unknown actors skipped
related: fields.world.anchorEffects.affinity

## intents
stage: world_skeleton
required: false
scope: world/world.json reactions[].effects
summary_zh: 触发时启动的 NPC 意图/差事列表。
summary_en: NPC intents/tasks started when triggered.
limit_zh: 数组，可多项
limit_en: Array; multiple entries allowed
consequence_zh: 转为运行时意图并按时间推进
consequence_en: Registered as runtime intents and advanced over time
related: fields.world.intent.owner, fields.world.intent.goal

## items
stage: world_skeleton
required: false
scope: world/world.json reactions[].effects
summary_zh: 触发时对主角物品栏的增减列表。
summary_en: Protagonist inventory deltas applied when triggered.
limit_zh: 数组，可多项
limit_en: Array; multiple entries allowed
consequence_zh: 只作用于主角物品栏
consequence_en: Affects protagonist inventory only
related: fields.world.itemEffect.name, pipeline.items_inventory

## notice
stage: world_skeleton
required: false
scope: world/world.json reactions[].effects
summary_zh: 内部 GM 提示文本，反应触发时追加到 reactionNotices。
summary_en: Internal GM notice appended to reactionNotices when triggered.
consequence_zh: 进入事实层上下文作为提醒，不是玩家可见事件；不自动改变状态
consequence_en: Injected into fact-layer context as a reminder, not a player event; does not change state itself
related: fields.world.reactionEffects.flags
