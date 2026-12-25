# world.fact

## id
stage: world_skeleton
required: true
scope: world/world.json facts[]
summary_zh: 世界事实唯一 ID（建议 fct_ 前缀）。
summary_en: Unique world fact id (fct_ prefix recommended).
limit_zh: 1–16 字符，仅字母/数字/下划线/连字符
limit_en: 1-16 chars; letters/digits/underscore/hyphen
consequence_zh: 作为 orgKnowledge.factId 引用目标；缺失/重复/非法阻断校验
consequence_en: Referenced by orgKnowledge.factId; missing/duplicate/invalid ids block validation
related: fields.world.fact.text, constraints.unique_ids
error: world_fact_missing_id, duplicate_world_fact, id_too_long, invalid_id

## text
stage: world_skeleton
required: true
scope: world/world.json facts[]
summary_zh: 世界事实正文（长期真相/规则/地点说明），会进入世界/角色知识上下文。
summary_en: World fact text (durable truth/rule/place) injected into world/character knowledge context.
limit_zh: 非空，≤1024 字符
limit_en: Non-empty, ≤1024 chars
consequence_zh: 作为长期事实影响 GM 与知道它的角色；锁定事实若未写 keywords，其全文也会被关键词守卫匹配
consequence_en: Informs the GM and characters who know it; if keywords are absent on a locked fact, the full text is used by the reveal guard
related: fields.world.fact.keywords, rules.narrative_guard
error: world_fact_missing_text, world_fact_text_too_long

## lockedUntil
stage: world_skeleton
required: false
scope: world/world.json facts[]
summary_zh: 可选剧情锁：到达该节点所在进度前，这条事实被视为未解锁。
summary_en: Optional story lock: the fact stays locked until that node's progression is reached.
limit_zh: 必须是任意 arc 中已存在的 node id
limit_en: Must be an existing node id in any arc
consequence_zh: 当前 active arc 进度到达该节点后解锁；之前叙事/选项命中其 keywords 会被硬拦截并重写；写错 node id 阻断校验
consequence_en: Unlocks once the active arc reaches that node; before then narration/options hitting its keywords are hard-rejected and rewritten; bad node id blocks validation
related: fields.world.fact.keywords, pipeline.locked_facts, rules.narrative_guard
error: unknown_locked_until, world_fact_locked_without_keywords

## keywords
stage: world_skeleton
required: false
scope: world/world.json facts[]
summary_zh: 事实关键词；对 lockedUntil 事实是叙事防提前泄露的匹配词，也帮助检索与主题关联。
summary_en: Fact keywords; for lockedUntil facts these terms drive the narrative reveal guard, and they help search and indexing.
limit_zh: 字符串数组，建议 2–5 个有区分度的词
limit_en: Array of strings; 2-5 distinctive terms recommended
consequence_zh: lockedUntil 事实没有 keywords 会触发 world_fact_locked_without_keywords 警告；匹配采用归一小写/去标点/全半角；泛词会误拦截
consequence_en: Missing keywords on a locked fact warns world_fact_locked_without_keywords; matching normalizes case/punctuation/width; generic words cause false blocks
related: fields.world.fact.lockedUntil, rules.narrative_guard, pipeline.locked_facts
error: world_fact_locked_without_keywords
