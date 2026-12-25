## flag
stage: arcs
scope: arcs/{dir}/arc.json endings[].rules[]
summary: flag 原语：判定存档 flags 中该 flag 的值。
limit: 非空 flag 名；每条规则只用 flag/npc/threat 之一作为原语
consequence: 当前 flag 为真（或等于 equals）时规则满足；flag 规则还可带 evidence 关键词做证据约束
related: fields.arc.endingRule.equals, fields.arc.endingRule.evidenceAll, rules.evidence_rules, pipeline.ending_resolution

## equals
stage: arcs
scope: arcs/{dir}/arc.json endings[].rules[]
summary: flag 期望值；省略时要求 flag 为 true。
consequence: 写 false 可用于“flag 为假/未设置”触发结局
related: fields.arc.endingRule.flag

## evidenceAll
stage: arcs
scope: arcs/{dir}/arc.json endings[].rules[]
summary: 证据词组数组：每个词组至少命中一个关键词，flag 才被信任。
limit: array(array(string))；示例 [["钥匙","铜钥"],["交出","递出"]]
consequence: 在叙事/玩家/事件证据文本中做子串匹配；模型写出的结局 flag 若缺乏本回合证据会被引擎过滤（不写入状态）；旧式平铺字符串数组不再接受（解析报 parse_error）
related: fields.arc.endingRule.evidenceAny, rules.evidence_rules

## evidenceAny
stage: arcs
scope: arcs/{dir}/arc.json endings[].rules[]
summary: 证据关键词数组：任一关键词命中即满足 flag 证据。
limit: array(string)
consequence: 与 evidenceAll 同时声明时两者都要满足；旧式单个字符串不再接受（解析报 parse_error）
related: fields.arc.endingRule.evidenceAll, rules.evidence_rules

## npc
stage: arcs
scope: arcs/{dir}/arc.json endings[].rules[]
summary: npc 原语：按角色名检查其运行时状态。
limit: 角色名（与 npc_status 键一致）
consequence: 配合 in 判断 captured/dead/left/free；缺省状态为 free
related: fields.arc.endingRule.in

## in
stage: arcs
scope: arcs/{dir}/arc.json endings[].rules[]
summary: npc 原语允许的状态列表（captured/dead/left/free）。
limit: array(string)，如 ["captured","dead"]
consequence: 当前 npc 状态等于列表任一项时满足；JSON 键必须是 in（强类型字段）
related: fields.arc.endingRule.npc

## threat
stage: arcs
scope: arcs/{dir}/arc.json endings[].rules[]
summary: threat 原语：检查某威胁是否已完成（走完所有 steps）。
limit: 威胁名称（与本 arc threats[].name 一致）
consequence: 配合 completed 判断；也用于 failOutcome 之外的主动结局
related: fields.arc.endingRule.completed, fields.arc.threat.name

## completed
stage: arcs
scope: arcs/{dir}/arc.json endings[].rules[]
summary: threat 原语期望的完成状态，默认 true。
consequence: false 可用于“威胁尚未完成”条件

## hint
stage: arcs
scope: arcs/{dir}/arc.json endings[].rules[]
summary: 给作者/模型的判定提示（说明何时该 flag/状态成立）。
consequence: 仅说明/上下文，不参与判定
