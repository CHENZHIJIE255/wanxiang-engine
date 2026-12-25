## id
stage: arcs
scope: arcs/{dir}/arc.json endings[]
summary: Unique ending id (e.g. e1), unique in the arc; referenced by threat.failOutcome.
limit: Non-empty, unique in the arc
consequence: Used as runtime ending value and failOutcome reference; missing/duplicate blocks validation
related: fields.arc.threat.failOutcome, pipeline.ending_resolution

## cond
stage: arcs
scope: arcs/{dir}/arc.json endings[]
summary: Human-readable condition description (documentation only, not evaluated).
consequence: Evaluation uses rules only

## match
stage: arcs
scope: arcs/{dir}/arc.json endings[]
summary: Rule combination mode: all (default) or any.
limit: all or any
consequence: any matches on first satisfied rule; anything other than any is treated as all; endings evaluate in list order, first match wins
related: fields.arc.endingRule.flag, pipeline.ending_resolution

## result
stage: arcs
scope: arcs/{dir}/arc.json endings[]
summary: Ending outcome summary (readable text).
consequence: Display/reference text; not used in rule evaluation

## rules
stage: arcs
scope: arcs/{dir}/arc.json endings[]
summary: Ending rule list (non-empty; each rule needs one primitive: flag/npc/threat).
limit: Array, at least 1 item
consequence: EndingResolver derives endings in order after state apply each turn; empty/invalid primitive rules fail or report ending_invalid_rule
related: fields.arc.endingRule.flag, fields.arc.endingRule.npc, fields.arc.endingRule.threat, rules.ending_rules, pipeline.ending_resolution

## text
stage: arcs
scope: arcs/{dir}/arc.json endings[]
summary: Ending text shown to the player.
limit: Non-empty
consequence: Empty blocks validation; keep consistent with result/cond
