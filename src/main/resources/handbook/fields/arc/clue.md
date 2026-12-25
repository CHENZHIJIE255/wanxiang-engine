# arc.clue

## id
stage: arcs
required: true
scope: arcs/<dir>/arc.json clues[]
summary_zh: 线索唯一 ID（建议 cl_ 前缀），全草稿唯一。
summary_en: Unique clue id (cl_ prefix recommended), unique across the draft.
limit_zh: 1–16 字符，仅字母/数字/下划线/连字符
limit_en: 1-16 chars; letters/digits/underscore/hyphen
consequence_zh: 作为解锁/线索视图的持久 id；重复/非法阻断校验
consequence_en: Persistent id for unlocked clue views; duplicates/invalid ids block validation
related: pipeline.clue_unlock, constraints.unique_ids
error: clue_missing_id, duplicate_clue, id_too_long, invalid_id

## nodeId
stage: arcs
required: true
scope: arcs/<dir>/arc.json clues[]
summary_zh: 所属节点 ID，必须是同一 arc 内已有节点。
summary_en: Owning node id; must exist in the same arc.
consequence_zh: 玩家到达该节点时此线索解锁；未知/跨 arc 节点阻断校验
consequence_en: Unlocks when the player reaches this node; unknown/cross-arc node blocks validation
related: fields.arc.node.id, pipeline.clue_unlock
error: clue_unknown_node

## content
stage: arcs
required: true
scope: arcs/<dir>/arc.json clues[]
summary_zh: 线索正文（玩家可见、简洁可追溯）。
summary_en: Clue content (player-visible, concise and traceable).
limit_zh: 非空，≤512 字符
limit_en: Non-empty, ≤512 chars
consequence_zh: 解锁后进入玩家线索/上下文；缺失/超长阻断校验
consequence_en: Enters player clues/context after unlock; missing/overlong blocks validation
error: clue_missing_content, clue_content_too_long
