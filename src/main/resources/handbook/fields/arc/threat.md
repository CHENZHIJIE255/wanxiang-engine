# arc.threat

## name
stage: arcs
required: true
scope: arcs/<dir>/arc.json threats[]
summary_zh: 威胁名称；与 npc_status 角色名、endingRule.threat 引用对应。
summary_en: Threat name; matches character names in npc_status and endingRule.threat references.
limit_zh: 非空
limit_en: Non-empty
consequence_zh: 为空阻断校验；同名才能冻结/判定与引用
consequence_en: Empty blocks validation; freezes/evaluation references need matching name
error: threat_missing_name

## steps
stage: arcs
required: true
scope: arcs/<dir>/arc.json threats[]
summary_zh: 威胁推进步骤列表（非空）；每一步推进一步时间。
summary_en: Threat progression steps (non-empty); each step advances with time.
limit_zh: 非空数组；每项字符串或对象
limit_en: Non-empty array; strings or objects per entry
consequence_zh: 按 hoursPerStep 推进，走到最后一步触发 failOutcome；步骤文本用于事件/提醒
consequence_en: Advances by hoursPerStep and triggers failOutcome at final step; step text feeds events/notices
related: pipeline.threat_progression
error: threat_missing_steps

## hoursPerStep
stage: arcs
required: false
scope: arcs/<dir>/arc.json threats[]
summary_zh: 每推进一步所需游戏小时数，默认 2.0；必须 >0。
summary_en: Game hours per threat step, default 2.0; must be >0.
limit_zh: >0
limit_en: >0
consequence_zh: <=0 阻断校验；每回合时间推进时累加并在达标时前进一步
consequence_en: <=0 blocks validation; accumulated as game time passes each turn and advances when reached
related: pipeline.threat_progression
error: threat_invalid_hours

## failOutcome
stage: arcs
required: false
scope: arcs/<dir>/arc.json threats[]
summary_zh: 威胁走完所有步骤时触发的结局 ID，必须属于同一 arc。
summary_en: Ending id triggered when all steps complete; must exist in the same arc.
limit_zh: 必须是本 arc endings 中的 id
limit_en: Must be an ending id in this arc
consequence_zh: 走到头时引擎直接写入该结局并把 arc 置 DONE；未知 id 阻断校验；省略时默认 e1
consequence_en: On completion the engine writes that ending and marks arc DONE; unknown id blocks validation; defaults to e1 when omitted
related: fields.arc.ending.id, pipeline.threat_progression
error: threat_unknown_outcome

## places
stage: arcs
required: false
scope: arcs/<dir>/arc.json threats[]
summary_zh: 可选各步骤发生地点列表；非空时长度必须与 steps 相同。
summary_en: Optional place per step; when non-empty its length must equal steps length.
limit_zh: 空数组或与 steps 等长
limit_en: Empty array or same length as steps
consequence_zh: 按当前步骤索引显示威胁地点/提醒；不等长阻断校验
consequence_en: Indexed by current step for threat location/notices; length mismatch blocks validation
related: fields.arc.threat.steps
error: threat_places_mismatch
