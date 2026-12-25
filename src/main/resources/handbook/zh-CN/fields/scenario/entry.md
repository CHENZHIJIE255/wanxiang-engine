## day
stage: world_skeleton
scope: scenario.json entry
summary: 开局日期，默认 1；运行时时钟从此开始随回合推进。
limit: 建议 ≥1
consequence: 影响按 day/hour/minute 到点的 anchors 与事件日期

## hour
stage: world_skeleton
scope: scenario.json entry
summary: 开局小时（0–23），默认 8。
limit: 0–23
consequence: 与 day/minute 一起决定首个时间点的 anchors 是否立刻到点

## minute
stage: world_skeleton
scope: scenario.json entry
summary: 开局分钟（0–59），默认 0。
limit: 0–59
consequence: 用于精确对齐固定时间事件（anchors）

## location
stage: world_skeleton
scope: scenario.json entry
summary: 开局地区 ID，必须存在于 world/regions/*.json；决定主角初始位置。
limit: 必须是已有地区 id
consequence: 运行时按地区名称/层级匹配当前位置并记录已探索地区；不存在阻断校验
related: fields.world.region.id, constraints.region_hierarchy, concepts.world_model
