## flag
stage: world_skeleton
scope: world/world.json reactions[].when
summary: 条件 flag 名称；与 equals 一起判断当前存档 flags 值。
limit: 字符串；可省略
consequence: 当前 flag 真值必须等于 equals（省略时默认 true）
related: fields.world.reactionWhen.equals, pipeline.reactions

## equals
stage: world_skeleton
scope: world/world.json reactions[].when
summary: flag 期望值，默认 true；只有写了 flag 时生效。
consequence: false 可用于“flag 未设置/为假”时触发
related: fields.world.reactionWhen.flag

## eventContains
stage: world_skeleton
scope: world/world.json reactions[].when
summary: 单个事件摘要关键词；本回合任一 newEvents.summary 包含它即满足文本条件。
limit: 非空字符串
consequence: 与事件摘要做普通子串匹配（区分大小写由 Java contains 决定）

## eventContainsAny
stage: world_skeleton
scope: world/world.json reactions[].when
summary: 事件摘要关键词列表；任一命中即满足文本条件。
limit: 字符串数组；可多项
consequence: 与 eventContains 合并检查；文本条件为空时恒真
related: fields.world.reactionWhen.eventContains
