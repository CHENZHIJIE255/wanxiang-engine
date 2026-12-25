# world.reactionWhen

## flag
stage: world_skeleton
required: false
scope: world/world.json reactions[].when
summary_zh: 条件 flag 名称；与 equals 一起判断当前存档 flags 值。
summary_en: Condition flag name; paired with equals to check current save flags.
limit_zh: 字符串；可省略
limit_en: String; optional
consequence_zh: 当前 flag 真值必须等于 equals（省略时默认 true）
consequence_en: Current flag truthiness must equal equals (default true when omitted)
related: fields.world.reactionWhen.equals, pipeline.reactions

## equals
stage: world_skeleton
required: false
scope: world/world.json reactions[].when
summary_zh: flag 期望值，默认 true；只有写了 flag 时生效。
summary_en: Expected flag value, default true; only used when flag is present.
consequence_zh: false 可用于“flag 未设置/为假”时触发
consequence_en: false allows triggering when the flag is absent/false
related: fields.world.reactionWhen.flag

## eventContains
stage: world_skeleton
required: false
scope: world/world.json reactions[].when
summary_zh: 单个事件摘要关键词；本回合任一 newEvents.summary 包含它即满足文本条件。
summary_en: Single event-summary keyword; matches when any newEvents.summary this turn contains it.
limit_zh: 非空字符串
limit_en: Non-empty string
consequence_zh: 与事件摘要做普通子串匹配（区分大小写由 Java contains 决定）
consequence_en: Plain substring match against event summaries (case-sensitive via Java contains)

## eventContainsAny
stage: world_skeleton
required: false
scope: world/world.json reactions[].when
summary_zh: 事件摘要关键词列表；任一命中即满足文本条件。
summary_en: Event-summary keyword list; any needle matching satisfies the text condition.
limit_zh: 字符串数组；可多项
limit_en: Array of strings; multiple entries allowed
consequence_zh: 与 eventContains 合并检查；文本条件为空时恒真
consequence_en: Checked together with eventContains; if no needles are present text condition is true
related: fields.world.reactionWhen.eventContains
