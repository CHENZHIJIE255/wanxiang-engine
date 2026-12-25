## id
stage: arcs
scope: arcs/{dir}/arc.json
summary: 支线唯一 ID（建议 a_ 前缀），全草稿唯一。
consequence: 作为 scenario.startArc 的引用目标；缺失/重复/非法阻断校验
related: constraints.arc_structure, constraints.unique_ids

## kind
stage: arcs
scope: arcs/{dir}/arc.json
summary: 支线类型：MAIN / SIDEQUEST / DAILY，默认 SIDEQUEST。
consequence: 用于剧本展示/分类；其他值阻断校验

## title
stage: arcs
scope: arcs/{dir}/arc.json
summary: 支线标题。
limit: 非空
consequence: 为空阻断校验；用于界面与记录展示

## windowFromHour
stage: arcs
scope: arcs/{dir}/arc.json
summary: 支线可发生时间窗起点（游戏小时），默认 0；当前为设定/展示字段。
limit: 整数小时
consequence: 不自动结束支线；用于作者设定与未来过滤

## windowToHour
stage: arcs
scope: arcs/{dir}/arc.json
summary: 支线可发生时间窗终点（游戏小时），默认 48。
limit: 整数小时；应大于起点
consequence: 当前仅设定/展示，不自动触发结局

## status
stage: arcs
scope: arcs/{dir}/arc.json
summary: 支线状态，默认 ACTIVE；发布/运行时可能变为 DONE。
consequence: 开局激活 startArc；结局触发后引擎把 arc.status 置为 DONE
related: pipeline.ending_resolution

## cause
stage: arcs
scope: arcs/{dir}/arc.json
summary: 可选起因文本；有 cause.md 文件时运行时优先使用 cause.md。
consequence: 解释为什么发生该支线；建议同时写 cause.md
related: constraints.arc_notes

## truth
stage: arcs
scope: arcs/{dir}/arc.json
summary: 可选 GM 真相文本；有 truth.md 文件时运行时优先使用 truth.md。
consequence: GM 专用真相，不应直接展示给玩家；建议同时写 truth.md
related: constraints.arc_notes, concepts.public_secret

## nodes
stage: arcs
scope: arcs/{dir}/arc.json
summary: 节点列表（至少 1 个），按 ord 升序推进。
consequence: 节点必须含 id/ord/scene/options；无节点阻断校验；当前节点由运行时 nodeOrd 索引
related: fields.arc.node.ord, pipeline.node_advance, constraints.arc_structure

## endings
stage: arcs
scope: arcs/{dir}/arc.json
summary: 结局列表；按数组顺序检查，首个匹配生效（空给出警告）。
consequence: 每条结局规则由 flag/npc/threat 原语驱动；所有结局不匹配时游戏继续推进节点/时间
related: fields.arc.ending.rules, pipeline.ending_resolution, rules.ending_rules

## clues
stage: arcs
scope: arcs/{dir}/arc.json
summary: 线索列表；玩家到达 clue.nodeId 所在节点时解锁。
consequence: 线索必须绑定本 arc 节点；内容玩家可见且 ≤512 字符；解锁后进入上下文/线索视图
related: fields.arc.clue.nodeId, pipeline.clue_unlock

## threats
stage: arcs
scope: arcs/{dir}/arc.json
summary: 威胁列表；随时间推进制造压力（空给出警告）。
consequence: 每个威胁按 hoursPerStep 自动前进，走到最后一步触发 failOutcome 结局；被擒/死亡冻结
related: fields.arc.threat.hoursPerStep, fields.arc.threat.failOutcome, pipeline.threat_progression, constraints.threat_structure
