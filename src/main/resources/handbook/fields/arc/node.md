# arc.node

## id
stage: arcs
required: true
scope: arcs/<dir>/arc.json nodes[]
summary_zh: 节点唯一 ID（建议 n1 等短 ID），全草稿唯一。
summary_en: Unique node id (short ids like n1 recommended), unique across the draft.
limit_zh: 1–16 字符，仅字母/数字/下划线/连字符
limit_en: 1-16 chars; letters/digits/underscore/hyphen
consequence_zh: 作为 clue.nodeId 与事实 lockedUntil 的引用目标；重复/非法阻断校验
consequence_en: Referenced by clue.nodeId and fact.lockedUntil; duplicates/invalid ids block validation
related: constraints.unique_ids, fields.arc.clue.nodeId, fields.world.fact.lockedUntil
error: node_missing_id, duplicate_node, id_too_long, invalid_id

## ord
stage: arcs
required: true
scope: arcs/<dir>/arc.json nodes[]
summary_zh: 节点顺序号，必须为正整数且本 arc 内唯一；运行时按 ord 升序推进。
summary_en: Node order number; positive and unique within the arc; runtime advances by ascending ord.
limit_zh: 正整数，arc 内唯一
limit_en: Positive integer, unique in the arc
consequence_zh: 节点推进与 lockedUntil/线索解锁按 ord 位置判定；重复/非正阻断校验
consequence_en: Node progression, lockedUntil and clue unlock use ord position; duplicates/non-positive block validation
related: pipeline.node_advance
error: node_invalid_ord, node_duplicate_ord

## scene
stage: arcs
required: true
scope: arcs/<dir>/arc.json nodes[]
summary_zh: 节点场景描述，注入叙事上下文提示当前场面。
summary_en: Node scene description injected into narrative context for the current scene.
limit_zh: 非空
limit_en: Non-empty
consequence_zh: 为空阻断校验；场景文本影响模型对当前局面的理解
consequence_en: Empty blocks validation; shapes model understanding of the current scene
error: node_missing_scene

## options
stage: arcs
required: true
scope: arcs/<dir>/arc.json nodes[]
summary_zh: 当前节点的行动选项列表（至少 1 条，推荐 4 条 talk/investigate/push/risk）。
summary_en: Action options for this node (at least 1; 4 talk/investigate/push/risk recommended).
limit_zh: 数组，至少 1 项
limit_en: Array, at least 1 item
consequence_zh: 选项文本展示给玩家；kind 只能 talk/investigate/push/risk；开放选项由模型根据行动生成
consequence_en: Option text is presented to the player; kind must be talk/investigate/push/risk; open actions can still be attempted
related: fields.arc.option.kind, fields.arc.option.text
error: node_no_options, option_missing_text, option_invalid_kind

## goal
stage: arcs
required: false
scope: arcs/<dir>/arc.json nodes[]
summary_zh: 节点目标描述，帮助角色/叙事围绕当前目标推进。
summary_en: Node goal description guiding characters/narration.
consequence_zh: 注入叙事上下文；不直接触发推进
consequence_en: Injected into narrative context; does not trigger advance itself

## advanceAnyFlags
stage: arcs
required: false
scope: arcs/<dir>/arc.json nodes[]
summary_zh: 推进条件：任一列出的 flag 为 true 时本节点自动推进。
summary_en: Advance condition: node auto-advances when any listed flag is true.
limit_zh: 字符串数组，flag 名
limit_en: Array of flag names
consequence_zh: 每回合检查存档 flags；命中则进入下一节点（约 12 小时/回合见 pipeline.turn 约束）；这是数据驱动推进，不依赖模型写 advance
consequence_en: Checked against save flags each turn; hit advances to next node; data-driven so progression does not depend on model writing advance
related: pipeline.node_advance, fields.world.reactionEffects.flags

## advanceOnLocation
stage: arcs
required: false
scope: arcs/<dir>/arc.json nodes[]
summary_zh: 推进条件：当前地点文本/地区 id 命中所列 token（或位于其子地区）时自动推进。
summary_en: Advance condition: auto-advances when current location text/id matches a token (or descendant region).
limit_zh: 字符串数组，地点名/id/子串
limit_en: Array of location names/ids/substrings
consequence_zh: 运行时会解析地区层级做匹配；适合“到达某地”推进
consequence_en: Runtime matches with region hierarchy; good for arrive-at-place progression
related: pipeline.node_advance, constraints.region_hierarchy

## advanceAnyKeywords
stage: arcs
required: false
scope: arcs/<dir>/arc.json nodes[]
summary_zh: 推进条件：本回合证据文本（叙事/facts/事件）出现任一关键词时自动推进。
summary_en: Advance condition: auto-advances when this turn's evidence (narration/facts/events) contains any keyword.
limit_zh: 字符串数组，关键词
limit_en: Array of keywords
consequence_zh: 匹配会排除同一分句里的否定用法（如“没有/别/未”等）；关键词过宽容易提前推进；没有任一推进条件的节点给 node_advance_missing 警告
consequence_en: Matching skips negated occurrences in the same clause; overly broad keywords advance too early; a node without any advance condition warns node_advance_missing
related: pipeline.node_advance, rules.evidence_rules
error: node_advance_missing
