## id
stage: world_skeleton
scope: world/world.json facts[]
summary: 世界事实唯一 ID（建议 fct_ 前缀）。
consequence: 作为 orgKnowledge.factId 引用目标；缺失/重复/非法阻断校验
related: fields.world.fact.text, constraints.unique_ids

## text
stage: world_skeleton
scope: world/world.json facts[]
summary: 世界事实正文（长期真相/规则/地点说明），会进入世界/角色知识上下文。
consequence: 作为长期事实影响 GM 与知道它的角色；锁定事实若未写 keywords，其全文也会被关键词守卫匹配
related: fields.world.fact.keywords, rules.narrative_guard

## lockedUntil
stage: world_skeleton
scope: world/world.json facts[]
summary: 可选剧情锁：到达该节点所在进度前，这条事实被视为未解锁。
limit: 必须是任意 arc 中已存在的 node id
consequence: 当前 active arc 进度到达该节点后解锁；之前叙事/选项命中其 keywords 会被硬拦截并重写；写错 node id 阻断校验
related: fields.world.fact.keywords, pipeline.locked_facts, rules.narrative_guard

## keywords
stage: world_skeleton
scope: world/world.json facts[]
summary: 事实关键词；对 lockedUntil 事实是叙事防提前泄露的匹配词，也帮助检索与主题关联。
limit: 字符串数组，建议 2–5 个有区分度的词
consequence: lockedUntil 事实没有 keywords 会触发 world_fact_locked_without_keywords 警告；匹配采用归一小写/去标点/全半角；泛词会误拦截
related: fields.world.fact.lockedUntil, rules.narrative_guard, pipeline.locked_facts
