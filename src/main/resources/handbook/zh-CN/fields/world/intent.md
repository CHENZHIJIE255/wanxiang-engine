## owner
stage: world_skeleton
scope: world/world.json anchors[].effects.intents[] or reactions[].effects.intents[]
summary: 执行意图的角色名或角色 id；运行时查无此角色则该项被忽略。
limit: 建议写已有角色 id 或角色名
consequence: 意图会挂在 owner 名下生成幕后事件；必须能被角色表找到

## goal
stage: world_skeleton
scope: world/world.json anchors[].effects.intents[] or reactions[].effects.intents[]
summary: 意图/差事的目标描述；为空会被运行时忽略。
consequence: 用于 context/提醒和 intent_updates 匹配

## steps
stage: world_skeleton
scope: world/world.json anchors[].effects.intents[] or reactions[].effects.intents[]
summary: 意图步骤描述列表；为空时运行时把 goal 作为唯一步骤。
limit: 字符串数组；运行时最多保留 6 步
consequence: 按时间推进时为每一步生成世界事件与提醒
related: fields.world.intent.hoursPerStep, fields.world.intent.minutesPerStep

## hoursPerStep
stage: world_skeleton
scope: world/world.json anchors[].effects.intents[] or reactions[].effects.intents[]
summary: 每步所需游戏小时数；与 minutesPerStep 二选一，默认按 1 小时/步。
limit: 正数
consequence: 运行时换算成分钟并夹在 5–1440 分钟/步

## minutesPerStep
stage: world_skeleton
scope: world/world.json anchors[].effects.intents[] or reactions[].effects.intents[]
summary: 每步所需游戏分钟数；优先于 hoursPerStep。
limit: 正数
consequence: 运行时夹在 5–1440 分钟/步
