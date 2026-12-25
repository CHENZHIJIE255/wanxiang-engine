# world.reaction

## id
stage: world_skeleton
required: false
scope: world/world.json reactions[]
summary_zh: 反应规则 ID（建议 rx_ 前缀），用于 once=true 时记录已触发状态。
summary_en: Reaction rule id (rx_ prefix recommended), used to remember fired once-rules.
limit_zh: 1–16 字符，仅字母/数字/下划线/连字符
limit_en: 1-16 chars; letters/digits/underscore/hyphen
consequence_zh: 省略时运行时用 reaction_<index>；建议显式稳定 id 便于追踪
consequence_en: Defaults to reaction_<index>; explicit stable ids ease tracing
related: pipeline.reactions

## once
stage: world_skeleton
required: false
scope: world/world.json reactions[]
summary_zh: 是否只触发一次，默认 true。
summary_en: Whether the reaction fires only once, default true.
consequence_zh: true 时触发后记入 eventReactionsFired；false 可重复触发
consequence_en: When true, fired ids are recorded in eventReactionsFired; false allows repeat firing
related: pipeline.reactions

## when
stage: world_skeleton
required: false
scope: world/world.json reactions[]
summary_zh: 反应触发条件对象（flag/equals 与 eventContains/eventContainsAny）。
summary_en: Reaction trigger condition object (flag/equals and eventContains/eventContainsAny).
consequence_zh: 写出的条件按 AND 组合；没有任何条件时恒真；文本匹配只看本回合 newEvents 的 summary
consequence_en: Present conditions are ANDed; no conditions means always true; text matching checks this turn's newEvents summaries only
related: fields.world.reactionWhen.flag, fields.world.reactionWhen.eventContainsAny, pipeline.reactions

## effects
stage: world_skeleton
required: false
scope: world/world.json reactions[]
summary_zh: 反应触发后由引擎应用的效果对象（含 notice 内部 GM 提示）。
summary_en: Effects applied when the reaction fires (including notice for internal GM hints).
consequence_zh: 反应触发时自动应用 flags/facts/affinity/intents/items；notice 只进入内部提醒，不自动展示为玩家事件
consequence_en: Automatically applies flags/facts/affinity/intents/items; notice enters internal notices, not a player event
related: fields.world.reactionEffects.notice, fields.world.reactionEffects.flags, pipeline.reactions
