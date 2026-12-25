# arc.ending

## id
stage: arcs
required: true
scope: arcs/<dir>/arc.json endings[]
summary_zh: 结局唯一 ID（如 e1），本 arc 内唯一；threat.failOutcome 引用它。
summary_en: Unique ending id (e.g. e1), unique in the arc; referenced by threat.failOutcome.
limit_zh: 非空，arc 内唯一
limit_en: Non-empty, unique in the arc
consequence_zh: 作为 runtime ending 值与 failOutcome 引用；缺失/重复阻断校验
consequence_en: Used as runtime ending value and failOutcome reference; missing/duplicate blocks validation
related: fields.arc.threat.failOutcome, pipeline.ending_resolution
error: ending_missing_id, duplicate_ending

## cond
stage: arcs
required: false
scope: arcs/<dir>/arc.json endings[]
summary_zh: 人类可读结局条件说明（用于作者/玩家理解，不参与判定）。
summary_en: Human-readable condition description (documentation only, not evaluated).
consequence_zh: 判定只由 rules 驱动
consequence_en: Evaluation uses rules only

## match
stage: arcs
required: false
scope: arcs/<dir>/arc.json endings[]
summary_zh: 规则组合方式：all（全部满足，默认）或 any（任一满足）。
summary_en: Rule combination mode: all (default) or any.
limit_zh: all 或 any
limit_en: all or any
consequence_zh: any 遇任一满足立即命中；非 any 都按 all 处理；结局按数组顺序首个匹配生效
consequence_en: any matches on first satisfied rule; anything other than any is treated as all; endings evaluate in list order, first match wins
related: fields.arc.endingRule.flag, pipeline.ending_resolution

## result
stage: arcs
required: false
scope: arcs/<dir>/arc.json endings[]
summary_zh: 结局的结果摘要（可读文本）。
summary_en: Ending outcome summary (readable text).
consequence_zh: 展示/参考用；不参与规则判定
consequence_en: Display/reference text; not used in rule evaluation

## rules
stage: arcs
required: true
scope: arcs/<dir>/arc.json endings[]
summary_zh: 结局判定规则列表（非空；每条规则必须含一个原语：flag/npc/threat）。
summary_en: Ending rule list (non-empty; each rule needs one primitive: flag/npc/threat).
limit_zh: 数组，至少 1 条
limit_en: Array, at least 1 item
consequence_zh: 由 EndingResolver 在每回合状态落库后按顺序推导结局；规则为空/缺少原语会失效或报 ending_invalid_rule
consequence_en: EndingResolver derives endings in order after state apply each turn; empty/invalid primitive rules fail or report ending_invalid_rule
related: fields.arc.endingRule.flag, fields.arc.endingRule.npc, fields.arc.endingRule.threat, rules.ending_rules, pipeline.ending_resolution
error: ending_invalid_rule

## text
stage: arcs
required: true
scope: arcs/<dir>/arc.json endings[]
summary_zh: 结局展示文本（玩家看到的结局描述）。
summary_en: Ending text shown to the player.
limit_zh: 非空
limit_en: Non-empty
consequence_zh: 为空阻断校验；应与 result/cond 一致
consequence_en: Empty blocks validation; keep consistent with result/cond
error: ending_missing_text
