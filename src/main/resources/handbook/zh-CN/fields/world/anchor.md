## id
stage: world_skeleton
scope: world/world.json anchors[]
summary: 时间锚点唯一 ID（建议 an_ 前缀）。
consequence: 运行时写入 anchorsFired 防止重复触发；缺失/重复阻断校验
related: pipeline.anchors, constraints.anchors_structure

## day
stage: world_skeleton
scope: world/world.json anchors[]
summary: 锚点触发日（世界日），默认 1。
limit: ≥1
consequence: 与 hour/minute 组成触发时间；运行时时钟到达或越过且未触发时触发一次

## hour
stage: world_skeleton
scope: world/world.json anchors[]
summary: 锚点触发小时（0–23），默认 0。
limit: 0–23
consequence: 与 day/minute 共同决定到点时刻

## minute
stage: world_skeleton
scope: world/world.json anchors[]
summary: 锚点触发分钟（0–59），默认 0。
limit: 0–59
consequence: 精确对齐到点时刻

## event
stage: world_skeleton
scope: world/world.json anchors[]
summary: 到点时写入世界事件并注入下一回合事实上下文的事件描述。
consequence: 受 visible/witnessedBy 约束进入目击记录；缺失/超长阻断校验
related: fields.world.anchor.visible, fields.world.anchor.witnessedBy, pipeline.anchors

## missEffect
stage: world_skeleton
scope: world/world.json anchors[]
summary: 错过/失败后果提示文本，附加到锚点通知里告知 GM 如何表现后果。
consequence: 只是上下文提示，不会自动改 flags/数值；需要实际状态变化请写进 effects
related: fields.world.anchor.effects

## visible
stage: world_skeleton
scope: world/world.json anchors[]
summary: 是否对玩家可见，默认 true；false 时事件不推送给玩家但仍应用 effects。
consequence: visible=true 时主角默认计入目击者；false 时从目击者移除主角
related: fields.world.anchor.witnessedBy, pipeline.anchors

## witnessedBy
stage: world_skeleton
scope: world/world.json anchors[]
summary: 真正目击/知情者的角色名或角色 ID 列表；visible=true 时默认包含主角。
limit: 元素写已有角色 id 或角色名
consequence: 决定谁留下目击事件记录；visible=false 时主角会被移除，即使写进列表
related: fields.world.anchor.visible, pipeline.anchors

## notice
stage: world_skeleton
scope: world/world.json anchors[]
summary: 可选额外提醒文本，追加到锚点通知中供 GM 参考。
consequence: 仅进入 GM/事实上下文提示，不是玩家可见事件正文

## effects
stage: world_skeleton
scope: world/world.json anchors[]
summary: 锚点触发后由引擎自动应用的效果对象。
consequence: 到点即应用，不依赖模型选择；flags/facts/affinity/intents/items 可写多项
related: fields.world.anchorEffects.flags, fields.world.anchorEffects.affinity, pipeline.anchors, constraints.anchors_structure
