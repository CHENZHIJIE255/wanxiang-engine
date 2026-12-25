# arc

## id
stage: arcs
required: true
scope: arcs/<dir>/arc.json
summary_zh: 支线唯一 ID（建议 a_ 前缀），全草稿唯一。
summary_en: Unique arc id (a_ prefix recommended), unique across the draft.
limit_zh: 1–16 字符，仅字母/数字/下划线/连字符
limit_en: 1-16 chars; letters/digits/underscore/hyphen
consequence_zh: 作为 scenario.startArc 的引用目标；缺失/重复/非法阻断校验
consequence_en: Referenced by scenario.startArc; missing/duplicate/invalid blocks validation
related: constraints.arc_structure, constraints.unique_ids
error: arc_missing_id, duplicate_arc, id_too_long, invalid_id

## kind
stage: arcs
required: false
scope: arcs/<dir>/arc.json
summary_zh: 支线类型：MAIN / SIDEQUEST / DAILY，默认 SIDEQUEST。
summary_en: Arc kind: MAIN / SIDEQUEST / DAILY, default SIDEQUEST.
limit_zh: MAIN、SIDEQUEST、DAILY 之一
limit_en: One of MAIN, SIDEQUEST, DAILY
consequence_zh: 用于剧本展示/分类；其他值阻断校验
consequence_en: Used for library display/classification; other values block validation
error: invalid_enum

## title
stage: arcs
required: true
scope: arcs/<dir>/arc.json
summary_zh: 支线标题。
summary_en: Arc title.
limit_zh: 非空
limit_en: Non-empty
consequence_zh: 为空阻断校验；用于界面与记录展示
consequence_en: Empty blocks validation; shown in UI/records
error: arc_missing_title

## windowFromHour
stage: arcs
required: false
scope: arcs/<dir>/arc.json
summary_zh: 支线可发生时间窗起点（游戏小时），默认 0；当前为设定/展示字段。
summary_en: Arc active window start hour, default 0; descriptive/config field.
limit_zh: 整数小时
limit_en: Integer hours
consequence_zh: 不自动结束支线；用于作者设定与未来过滤
consequence_en: Does not auto-expire arcs; descriptive setting

## windowToHour
stage: arcs
required: false
scope: arcs/<dir>/arc.json
summary_zh: 支线可发生时间窗终点（游戏小时），默认 48。
summary_en: Arc active window end hour, default 48.
limit_zh: 整数小时；应大于起点
limit_en: Integer hours; should be greater than start
consequence_zh: 当前仅设定/展示，不自动触发结局
consequence_en: Descriptive only; does not auto-trigger endings

## status
stage: arcs
required: false
scope: arcs/<dir>/arc.json
summary_zh: 支线状态，默认 ACTIVE；发布/运行时可能变为 DONE。
summary_en: Arc status, default ACTIVE; may become DONE after publish/runtime.
consequence_zh: 开局激活 startArc；结局触发后引擎把 arc.status 置为 DONE
consequence_en: startArc becomes active; engine sets arc.status to DONE when an ending resolves
related: pipeline.ending_resolution

## cause
stage: arcs
required: false
scope: arcs/<dir>/arc.json
summary_zh: 可选起因文本；有 cause.md 文件时运行时优先使用 cause.md。
summary_en: Optional cause text; runtime prefers cause.md when that file exists.
consequence_zh: 解释为什么发生该支线；建议同时写 cause.md
consequence_en: Explains why the arc happens; prefer authoring cause.md too
related: constraints.arc_notes

## truth
stage: arcs
required: false
scope: arcs/<dir>/arc.json
summary_zh: 可选 GM 真相文本；有 truth.md 文件时运行时优先使用 truth.md。
summary_en: Optional GM truth text; runtime prefers truth.md when that file exists.
consequence_zh: GM 专用真相，不应直接展示给玩家；建议同时写 truth.md
consequence_en: GM-only truth never shown directly to players; prefer authoring truth.md too
related: constraints.arc_notes, concepts.public_secret

## nodes
stage: arcs
required: true
scope: arcs/<dir>/arc.json
summary_zh: 节点列表（至少 1 个），按 ord 升序推进。
summary_en: Node list (at least 1), advanced in ascending ord order.
consequence_zh: 节点必须含 id/ord/scene/options；无节点阻断校验；当前节点由运行时 nodeOrd 索引
consequence_en: Each node needs id/ord/scene/options; no nodes blocks validation; runtime tracks current node by ord index
related: fields.arc.node.ord, pipeline.node_advance, constraints.arc_structure
error: arc_no_nodes, node_missing_id, duplicate_node, node_invalid_ord, node_duplicate_ord, node_missing_scene, node_no_options, node_advance_missing

## endings
stage: arcs
required: false
scope: arcs/<dir>/arc.json
summary_zh: 结局列表；按数组顺序检查，首个匹配生效（空给出警告）。
summary_en: Ending list checked in order, first match wins (empty warns).
consequence_zh: 每条结局规则由 flag/npc/threat 原语驱动；所有结局不匹配时游戏继续推进节点/时间
consequence_en: Each ending is resolved from flag/npc/threat rule primitives; if none match, nodes/time keep advancing
related: fields.arc.ending.rules, pipeline.ending_resolution, rules.ending_rules
error: arc_endings_missing, ending_missing_id, duplicate_ending, ending_missing_text, ending_invalid_rule

## clues
stage: arcs
required: false
scope: arcs/<dir>/arc.json
summary_zh: 线索列表；玩家到达 clue.nodeId 所在节点时解锁。
summary_en: Clue list; unlocked when the player reaches clue.nodeId.
consequence_zh: 线索必须绑定本 arc 节点；内容玩家可见且 ≤512 字符；解锁后进入上下文/线索视图
consequence_en: Clues must bind a node in the same arc, be player-visible, ≤512 chars; unlocked clues enter context/clue views
related: fields.arc.clue.nodeId, pipeline.clue_unlock
error: clue_missing_id, duplicate_clue, clue_unknown_node, clue_missing_content, clue_content_too_long, clue_node_unreachable_hint

## threats
stage: arcs
required: false
scope: arcs/<dir>/arc.json
summary_zh: 威胁列表；随时间推进制造压力（空给出警告）。
summary_en: Threat list creating time pressure (empty warns).
consequence_zh: 每个威胁按 hoursPerStep 自动前进，走到最后一步触发 failOutcome 结局；被擒/死亡冻结
consequence_en: Each threat advances by hoursPerStep and triggers failOutcome ending at the last step; captured/dead freezes it
related: fields.arc.threat.hoursPerStep, fields.arc.threat.failOutcome, pipeline.threat_progression, constraints.threat_structure
error: arc_threats_missing, threat_missing_name, threat_missing_steps, threat_invalid_hours, threat_places_mismatch, threat_unknown_outcome
