## id
stage: world_skeleton
scope: world/world.json facts[]
summary: Unique world fact id (fct_ prefix recommended).
consequence: Referenced by orgKnowledge.factId; missing/duplicate/invalid ids block validation
related: fields.world.fact.text, constraints.unique_ids

## text
stage: world_skeleton
scope: world/world.json facts[]
summary: World fact text (durable truth/rule/place) injected into world/character knowledge context.
consequence: Informs the GM and characters who know it; if keywords are absent on a locked fact, the full text is used by the reveal guard
related: fields.world.fact.keywords, rules.narrative_guard

## lockedUntil
stage: world_skeleton
scope: world/world.json facts[]
summary: Optional story lock: the fact stays locked until that node's progression is reached.
limit: Must be an existing node id in any arc
consequence: Unlocks once the active arc reaches that node; before then narration/options hitting its keywords are hard-rejected and rewritten; bad node id blocks validation
related: fields.world.fact.keywords, pipeline.locked_facts, rules.narrative_guard

## keywords
stage: world_skeleton
scope: world/world.json facts[]
summary: Fact keywords; for lockedUntil facts these terms drive the narrative reveal guard, and they help search and indexing.
limit: Array of strings; 2-5 distinctive terms recommended
consequence: Missing keywords on a locked fact warns world_fact_locked_without_keywords; matching normalizes case/punctuation/width; generic words cause false blocks
related: fields.world.fact.lockedUntil, rules.narrative_guard, pipeline.locked_facts
