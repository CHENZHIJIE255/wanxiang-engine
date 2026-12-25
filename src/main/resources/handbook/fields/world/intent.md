# world.intent

## owner
stage: world_skeleton
required: false
scope: world/world.json anchors[].effects.intents[] or reactions[].effects.intents[]
summary_zh: 执行意图的角色名或角色 id；运行时查无此角色则该项被忽略。
summary_en: Character name or id that owns the intent; ignored at runtime if not found.
limit_zh: 建议写已有角色 id 或角色名
limit_en: Prefer an existing character id or name
consequence_zh: 意图会挂在 owner 名下生成幕后事件；必须能被角色表找到
consequence_en: Intent events are attributed to the owner; owner must resolve in actor lookup

## goal
stage: world_skeleton
required: false
scope: world/world.json anchors[].effects.intents[] or reactions[].effects.intents[]
summary_zh: 意图/差事的目标描述；为空会被运行时忽略。
summary_en: Goal description for the intent; blank goals are ignored at runtime.
consequence_zh: 用于 context/提醒和 intent_updates 匹配
consequence_en: Used in context notices and intent_updates matching

## steps
stage: world_skeleton
required: false
scope: world/world.json anchors[].effects.intents[] or reactions[].effects.intents[]
summary_zh: 意图步骤描述列表；为空时运行时把 goal 作为唯一步骤。
summary_en: Intent step descriptions; when empty runtime uses goal as the only step.
limit_zh: 字符串数组；运行时最多保留 6 步
limit_en: Array of strings; runtime keeps at most 6 steps
consequence_zh: 按时间推进时为每一步生成世界事件与提醒
consequence_en: Each step emits events/notices as time advances
related: fields.world.intent.hoursPerStep, fields.world.intent.minutesPerStep

## hoursPerStep
stage: world_skeleton
required: false
scope: world/world.json anchors[].effects.intents[] or reactions[].effects.intents[]
summary_zh: 每步所需游戏小时数；与 minutesPerStep 二选一，默认按 1 小时/步。
summary_en: Game hours per step; alternative to minutesPerStep, defaults to 1 hour per step.
limit_zh: 正数
limit_en: Positive number
consequence_zh: 运行时换算成分钟并夹在 5–1440 分钟/步
consequence_en: Runtime converts to minutes and clamps to 5-1440 per step

## minutesPerStep
stage: world_skeleton
required: false
scope: world/world.json anchors[].effects.intents[] or reactions[].effects.intents[]
summary_zh: 每步所需游戏分钟数；优先于 hoursPerStep。
summary_en: Game minutes per step; takes precedence over hoursPerStep.
limit_zh: 正数
limit_en: Positive number
consequence_zh: 运行时夹在 5–1440 分钟/步
consequence_en: Runtime clamps to 5-1440 minutes per step
