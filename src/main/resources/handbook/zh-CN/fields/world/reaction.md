## id
stage: world_skeleton
scope: world/world.json reactions[]
summary: 反应规则 ID（建议 rx_ 前缀），用于 once=true 时记录已触发状态。
limit: 1–16 字符，仅字母/数字/下划线/连字符
consequence: 省略时运行时用 reaction_{index}；建议显式稳定 id 便于追踪
related: pipeline.reactions

## once
stage: world_skeleton
scope: world/world.json reactions[]
summary: 是否只触发一次，默认 true。
consequence: true 时触发后记入 eventReactionsFired；false 可重复触发
related: pipeline.reactions

## when
stage: world_skeleton
scope: world/world.json reactions[]
summary: 反应触发条件对象（flag/equals 与 eventContains/eventContainsAny）。
consequence: 写出的条件按 AND 组合；没有任何条件时恒真；文本匹配只看本回合 newEvents 的 summary
related: fields.world.reactionWhen.flag, fields.world.reactionWhen.eventContainsAny, pipeline.reactions

## effects
stage: world_skeleton
scope: world/world.json reactions[]
summary: 反应触发后由引擎应用的效果对象（含 notice 内部 GM 提示）。
consequence: 反应触发时自动应用 flags/facts/affinity/intents/items；notice 只进入内部提醒，不自动展示为玩家事件
related: fields.world.reactionEffects.notice, fields.world.reactionEffects.flags, pipeline.reactions
