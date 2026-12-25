## flags
stage: world_skeleton
scope: world/world.json reactions[].effects
summary: 设置 flag 映射：key=flag 名，value=布尔值，可多项。
limit: map(string, boolean)；key 非空
consequence: 写入存档 flags；反应触发时生效
related: fields.world.anchorEffects.flags, fields.world.reactionEffects.notice

## facts
stage: world_skeleton
scope: world/world.json reactions[].effects
summary: 追加到本局动态事实的文本列表。
limit: 字符串数组，可多项
consequence: 受动态事实去重/上限约束

## affinity
stage: world_skeleton
scope: world/world.json reactions[].effects
summary: NPC 好感调整映射：key=角色名或 id，value=数值增减，可多项。
limit: map(string, number)；key 用已有角色名或 id
consequence: 按 key 查角色写态度记录；未知角色跳过
related: fields.world.anchorEffects.affinity

## intents
stage: world_skeleton
scope: world/world.json reactions[].effects
summary: 触发时启动的 NPC 意图/差事列表。
limit: 数组，可多项
consequence: 转为运行时意图并按时间推进
related: fields.world.intent.owner, fields.world.intent.goal

## items
stage: world_skeleton
scope: world/world.json reactions[].effects
summary: 触发时对主角物品栏的增减列表。
limit: 数组，可多项
consequence: 只作用于主角物品栏
related: fields.world.itemEffect.name, pipeline.items_inventory

## notice
stage: world_skeleton
scope: world/world.json reactions[].effects
summary: 内部 GM 提示文本，反应触发时追加到 reactionNotices。
consequence: 进入事实层上下文作为提醒，不是玩家可见事件；不自动改变状态
related: fields.world.reactionEffects.flags
