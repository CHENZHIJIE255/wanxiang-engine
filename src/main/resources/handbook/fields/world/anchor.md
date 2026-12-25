# world.anchor

## id
stage: world_skeleton
required: true
scope: world/world.json anchors[]
summary_zh: 时间锚点唯一 ID（建议 an_ 前缀）。
summary_en: Unique anchor id (an_ prefix recommended).
limit_zh: 1–16 字符，仅字母/数字/下划线/连字符
limit_en: 1-16 chars; letters/digits/underscore/hyphen
consequence_zh: 运行时写入 anchorsFired 防止重复触发；缺失/重复阻断校验
consequence_en: Recorded in runtime anchorsFired to prevent re-firing; missing/duplicate blocks validation
related: pipeline.anchors, constraints.anchors_structure
error: anchor_missing_id, duplicate_anchor, id_too_long, invalid_id

## day
stage: world_skeleton
required: false
scope: world/world.json anchors[]
summary_zh: 锚点触发日（世界日），默认 1。
summary_en: Day the anchor fires (world day), default 1.
limit_zh: ≥1
limit_en: ≥1
consequence_zh: 与 hour/minute 组成触发时间；运行时时钟到达或越过且未触发时触发一次
consequence_en: Together with hour/minute sets due time; fires once when runtime clock reaches or passes it
error: anchor_invalid_day

## hour
stage: world_skeleton
required: false
scope: world/world.json anchors[]
summary_zh: 锚点触发小时（0–23），默认 0。
summary_en: Hour the anchor fires (0-23), default 0.
limit_zh: 0–23
limit_en: 0–23
consequence_zh: 与 day/minute 共同决定到点时刻
consequence_en: With day/minute defines the due time
error: anchor_invalid_hour

## minute
stage: world_skeleton
required: false
scope: world/world.json anchors[]
summary_zh: 锚点触发分钟（0–59），默认 0。
summary_en: Minute the anchor fires (0-59), default 0.
limit_zh: 0–59
limit_en: 0–59
consequence_zh: 精确对齐到点时刻
consequence_en: Precisely aligns the due time
error: anchor_invalid_minute

## event
stage: world_skeleton
required: true
scope: world/world.json anchors[]
summary_zh: 到点时写入世界事件并注入下一回合事实上下文的事件描述。
summary_en: Event description recorded and injected into the next turn fact context when due.
limit_zh: 非空，≤200 字符
limit_en: Non-empty, ≤200 chars
consequence_zh: 受 visible/witnessedBy 约束进入目击记录；缺失/超长阻断校验
consequence_en: Visible per visible/witnessedBy; missing/overlong blocks validation
related: fields.world.anchor.visible, fields.world.anchor.witnessedBy, pipeline.anchors
error: anchor_missing_event, anchor_event_too_long

## missEffect
stage: world_skeleton
required: false
scope: world/world.json anchors[]
summary_zh: 错过/失败后果提示文本，附加到锚点通知里告知 GM 如何表现后果。
summary_en: Missed/failure hint appended to the anchor notice for the GM.
consequence_zh: 只是上下文提示，不会自动改 flags/数值；需要实际状态变化请写进 effects
consequence_en: Context hint only; does not change flags/state automatically—put real state changes in effects
related: fields.world.anchor.effects

## visible
stage: world_skeleton
required: false
scope: world/world.json anchors[]
summary_zh: 是否对玩家可见，默认 true；false 时事件不推送给玩家但仍应用 effects。
summary_en: Whether the event is visible to the player, default true; false hides player push but still applies effects.
consequence_zh: visible=true 时主角默认计入目击者；false 时从目击者移除主角
consequence_en: When true the protagonist is a default witness; when false protagonist is removed from witnesses
related: fields.world.anchor.witnessedBy, pipeline.anchors

## witnessedBy
stage: world_skeleton
required: false
scope: world/world.json anchors[]
summary_zh: 真正目击/知情者的角色名或角色 ID 列表；visible=true 时默认包含主角。
summary_en: Character names or ids who witness the event; protagonist included by default when visible=true.
limit_zh: 元素写已有角色 id 或角色名
limit_en: Use existing character ids or names
consequence_zh: 决定谁留下目击事件记录；visible=false 时主角会被移除，即使写进列表
consequence_en: Determines who gets a witness event record; when visible=false the protagonist is removed even if listed
related: fields.world.anchor.visible, pipeline.anchors

## notice
stage: world_skeleton
required: false
scope: world/world.json anchors[]
summary_zh: 可选额外提醒文本，追加到锚点通知中供 GM 参考。
summary_en: Optional extra reminder appended to the anchor notice for the GM.
consequence_zh: 仅进入 GM/事实上下文提示，不是玩家可见事件正文
consequence_en: GM/fact-context hint only; not the player-facing event text

## effects
stage: world_skeleton
required: false
scope: world/world.json anchors[]
summary_zh: 锚点触发后由引擎自动应用的效果对象。
summary_en: Effects applied automatically by the engine when the anchor fires.
consequence_zh: 到点即应用，不依赖模型选择；flags/facts/affinity/intents/items 可写多项
consequence_en: Applied automatically when due regardless of model choice; flags/facts/affinity/intents/items may each hold multiple entries
related: fields.world.anchorEffects.flags, fields.world.anchorEffects.affinity, pipeline.anchors, constraints.anchors_structure
