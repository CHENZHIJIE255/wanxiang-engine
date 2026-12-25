## id
stage: arcs
scope: arcs/{dir}/arc.json nodes[]
summary: 节点唯一 ID（建议 n1 等短 ID），全草稿唯一。
consequence: 作为 clue.nodeId 与事实 lockedUntil 的引用目标；重复/非法阻断校验
related: constraints.unique_ids, fields.arc.clue.nodeId, fields.world.fact.lockedUntil

## ord
stage: arcs
scope: arcs/{dir}/arc.json nodes[]
summary: 节点顺序号，必须为正整数且本 arc 内唯一；运行时按 ord 升序推进。
limit: 正整数，arc 内唯一
consequence: 节点推进与 lockedUntil/线索解锁按 ord 位置判定；重复/非正阻断校验
related: pipeline.node_advance

## scene
stage: arcs
scope: arcs/{dir}/arc.json nodes[]
summary: 节点场景描述，注入叙事上下文提示当前场面。
limit: 非空
consequence: 为空阻断校验；场景文本影响模型对当前局面的理解

## options
stage: arcs
scope: arcs/{dir}/arc.json nodes[]
summary: 当前节点的行动选项列表（至少 1 条，推荐 4 条 talk/investigate/push/risk）。
limit: 数组，至少 1 项
consequence: 选项文本展示给玩家；kind 只能 talk/investigate/push/risk；开放选项由模型根据行动生成
related: fields.arc.option.kind, fields.arc.option.text

## goal
stage: arcs
scope: arcs/{dir}/arc.json nodes[]
summary: 节点目标描述，帮助角色/叙事围绕当前目标推进。
consequence: 注入叙事上下文；不直接触发推进

## advanceAnyFlags
stage: arcs
scope: arcs/{dir}/arc.json nodes[]
summary: 推进条件：任一列出的 flag 为 true 时本节点自动推进。
limit: 字符串数组，flag 名
consequence: 每回合检查存档 flags；命中则进入下一节点（约 12 小时/回合见 pipeline.turn 约束）；这是数据驱动推进，不依赖模型写 advance
related: pipeline.node_advance, fields.world.reactionEffects.flags

## advanceOnLocation
stage: arcs
scope: arcs/{dir}/arc.json nodes[]
summary: 推进条件：当前地点文本/地区 id 命中所列 token（或位于其子地区）时自动推进。
limit: 字符串数组，地点名/id/子串
consequence: 运行时会解析地区层级做匹配；适合“到达某地”推进
related: pipeline.node_advance, constraints.region_hierarchy

## advanceAnyKeywords
stage: arcs
scope: arcs/{dir}/arc.json nodes[]
summary: 推进条件：本回合证据文本（叙事/facts/事件）出现任一关键词时自动推进。
limit: 字符串数组，关键词
consequence: 匹配会排除同一分句里的否定用法（如“没有/别/未”等）；关键词过宽容易提前推进；没有任一推进条件的节点给 node_advance_missing 警告
related: pipeline.node_advance, rules.evidence_rules
