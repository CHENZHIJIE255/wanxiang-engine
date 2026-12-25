# arc.endingRule

## flag
stage: arcs
required: false
scope: arcs/<dir>/arc.json endings[].rules[]
summary_zh: flag 原语：判定存档 flags 中该 flag 的值。
summary_en: Flag primitive: evaluate a flag in save flags.
limit_zh: 非空 flag 名；每条规则只用 flag/npc/threat 之一作为原语
limit_en: Non-empty flag name; each rule should use only one primitive among flag/npc/threat
consequence_zh: 当前 flag 为真（或等于 equals）时规则满足；flag 规则还可带 evidence 关键词做证据约束
consequence_en: Rule passes when the flag is truthy (or equals equals); flag rules may add evidence keywords for support
related: fields.arc.endingRule.equals, fields.arc.endingRule.evidenceAll, rules.evidence_rules, pipeline.ending_resolution
error: ending_invalid_rule

## equals
stage: arcs
required: false
scope: arcs/<dir>/arc.json endings[].rules[]
summary_zh: flag 期望值；省略时要求 flag 为 true。
summary_en: Expected flag value; defaults to requiring flag true when omitted.
consequence_zh: 写 false 可用于“flag 为假/未设置”触发结局
consequence_en: false can trigger when flag is false/unset
related: fields.arc.endingRule.flag

## evidenceAll
stage: arcs
required: false
scope: arcs/<dir>/arc.json endings[].rules[]
summary_zh: 证据词组数组：每个词组至少命中一个关键词，flag 才被信任。
summary_en: Evidence keyword groups: at least one keyword in each group must match for the flag to count.
limit_zh: array<array<string>>；示例 [["钥匙","铜钥"],["交出","递出"]]
limit_en: array<array<string>>; e.g. [["key","brass"],["hand","give"]]
consequence_zh: 在叙事/玩家/事件证据文本中做子串匹配；模型写出的结局 flag 若缺乏本回合证据会被引擎过滤（不写入状态）；旧式平铺字符串数组不再接受（解析报 parse_error）
consequence_en: Substring-matches narration/player/event evidence; ending flags lacking this turn's evidence are filtered out by the engine; legacy flat string arrays are no longer accepted (parse_error)
related: fields.arc.endingRule.evidenceAny, rules.evidence_rules

## evidenceAny
stage: arcs
required: false
scope: arcs/<dir>/arc.json endings[].rules[]
summary_zh: 证据关键词数组：任一关键词命中即满足 flag 证据。
summary_en: Evidence keyword list: any matched keyword satisfies flag evidence.
limit_zh: array<string>
limit_en: array<string>
consequence_zh: 与 evidenceAll 同时声明时两者都要满足；旧式单个字符串不再接受（解析报 parse_error）
consequence_en: When both evidenceAny and evidenceAll are set, both must pass; legacy single string is no longer accepted (parse_error)
related: fields.arc.endingRule.evidenceAll, rules.evidence_rules

## npc
stage: arcs
required: false
scope: arcs/<dir>/arc.json endings[].rules[]
summary_zh: npc 原语：按角色名检查其运行时状态。
summary_en: NPC primitive: checks a character's runtime status by name.
limit_zh: 角色名（与 npc_status 键一致）
limit_en: Character name (must match npc_status key)
consequence_zh: 配合 in 判断 captured/dead/left/free；缺省状态为 free
consequence_en: Use with in to test captured/dead/left/free; missing status is free
related: fields.arc.endingRule.in
error: ending_invalid_rule

## in
stage: arcs
required: false
scope: arcs/<dir>/arc.json endings[].rules[]
summary_zh: npc 原语允许的状态列表（captured/dead/left/free）。
summary_en: Allowed statuses for the npc primitive (captured/dead/left/free).
limit_zh: array<string>，如 ["captured","dead"]
limit_en: array<string>, e.g. ["captured","dead"]
consequence_zh: 当前 npc 状态等于列表任一项时满足；JSON 键必须是 in（强类型字段）
consequence_en: Passes when current npc status equals any entry; JSON key remains in (typed field)
related: fields.arc.endingRule.npc

## threat
stage: arcs
required: false
scope: arcs/<dir>/arc.json endings[].rules[]
summary_zh: threat 原语：检查某威胁是否已完成（走完所有 steps）。
summary_en: Threat primitive: checks whether a threat completed all steps.
limit_zh: 威胁名称（与本 arc threats[].name 一致）
limit_en: Threat name matching this arc's threats[].name
consequence_zh: 配合 completed 判断；也用于 failOutcome 之外的主动结局
consequence_en: Use with completed; also useful for proactive endings beyond failOutcome
related: fields.arc.endingRule.completed, fields.arc.threat.name
error: ending_invalid_rule

## completed
stage: arcs
required: false
scope: arcs/<dir>/arc.json endings[].rules[]
summary_zh: threat 原语期望的完成状态，默认 true。
summary_en: Expected completion state for the threat primitive, default true.
consequence_zh: false 可用于“威胁尚未完成”条件
consequence_en: false can express "threat not yet completed"

## hint
stage: arcs
required: false
scope: arcs/<dir>/arc.json endings[].rules[]
summary_zh: 给作者/模型的判定提示（说明何时该 flag/状态成立）。
summary_en: Author/model hint explaining when this rule should hold.
consequence_zh: 仅说明/上下文，不参与判定
consequence_en: Documentation/context only; not evaluated
