# scenario.entry

## day
stage: world_skeleton
required: false
scope: scenario.json entry
summary_zh: 开局日期，默认 1；运行时时钟从此开始随回合推进。
summary_en: Opening day, default 1; runtime clock advances from here.
limit_zh: 建议 ≥1
limit_en: Should be ≥1
consequence_zh: 影响按 day/hour/minute 到点的 anchors 与事件日期
consequence_en: Affects anchors due at a day/hour/minute and event dates

## hour
stage: world_skeleton
required: false
scope: scenario.json entry
summary_zh: 开局小时（0–23），默认 8。
summary_en: Opening hour (0–23), default 8.
limit_zh: 0–23
limit_en: 0–23
consequence_zh: 与 day/minute 一起决定首个时间点的 anchors 是否立刻到点
consequence_en: With day/minute determines whether an anchor is immediately due

## minute
stage: world_skeleton
required: false
scope: scenario.json entry
summary_zh: 开局分钟（0–59），默认 0。
summary_en: Opening minute (0–59), default 0.
limit_zh: 0–59
limit_en: 0–59
consequence_zh: 用于精确对齐固定时间事件（anchors）
consequence_en: Used to align timed anchors precisely

## location
stage: world_skeleton
required: true
scope: scenario.json entry
summary_zh: 开局地区 ID，必须存在于 world/regions/*.json；决定主角初始位置。
summary_en: Opening region id existing in world/regions/*.json; sets the protagonist's initial location.
limit_zh: 必须是已有地区 id
limit_en: Must be an existing region id
consequence_zh: 运行时按地区名称/层级匹配当前位置并记录已探索地区；不存在阻断校验
consequence_en: Runtime resolves current place by region hierarchy and records visited regions; unknown id blocks validation
related: fields.world.region.id, constraints.region_hierarchy, concepts.world_model
error: missing_entry_location, unknown_entry_location
