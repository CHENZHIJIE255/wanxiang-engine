## id
stage: arcs
scope: arcs/{dir}/arc.json endings[]
summary: 结局唯一 ID（如 e1），本 arc 内唯一；threat.failOutcome 引用它。
limit: 非空，arc 内唯一
consequence: 作为 runtime ending 值与 failOutcome 引用；缺失/重复阻断校验
related: fields.arc.threat.failOutcome, pipeline.ending_resolution

## cond
stage: arcs
scope: arcs/{dir}/arc.json endings[]
summary: 人类可读结局条件说明（用于作者/玩家理解，不参与判定）。
consequence: 判定只由 rules 驱动

## match
stage: arcs
scope: arcs/{dir}/arc.json endings[]
summary: 规则组合方式：all（全部满足，默认）或 any（任一满足）。
limit: all 或 any
consequence: any 遇任一满足立即命中；非 any 都按 all 处理；结局按数组顺序首个匹配生效
related: fields.arc.endingRule.flag, pipeline.ending_resolution

## result
stage: arcs
scope: arcs/{dir}/arc.json endings[]
summary: 结局的结果摘要（可读文本）。
consequence: 展示/参考用；不参与规则判定

## rules
stage: arcs
scope: arcs/{dir}/arc.json endings[]
summary: 结局判定规则列表（非空；每条规则必须含一个原语：flag/npc/threat）。
limit: 数组，至少 1 条
consequence: 由 EndingResolver 在每回合状态落库后按顺序推导结局；规则为空/缺少原语会失效或报 ending_invalid_rule
related: fields.arc.endingRule.flag, fields.arc.endingRule.npc, fields.arc.endingRule.threat, rules.ending_rules, pipeline.ending_resolution

## text
stage: arcs
scope: arcs/{dir}/arc.json endings[]
summary: 结局展示文本（玩家看到的结局描述）。
limit: 非空
consequence: 为空阻断校验；应与 result/cond 一致
