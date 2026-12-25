## name
stage: arcs
scope: arcs/{dir}/arc.json threats[]
summary: 威胁名称；与 npc_status 角色名、endingRule.threat 引用对应。
limit: 非空
consequence: 为空阻断校验；同名才能冻结/判定与引用

## steps
stage: arcs
scope: arcs/{dir}/arc.json threats[]
summary: 威胁推进步骤列表（非空）；每一步推进一步时间。
limit: 非空数组；每项字符串或对象
consequence: 按 hoursPerStep 推进，走到最后一步触发 failOutcome；步骤文本用于事件/提醒
related: pipeline.threat_progression

## hoursPerStep
stage: arcs
scope: arcs/{dir}/arc.json threats[]
summary: 每推进一步所需游戏小时数，默认 2.0；必须 >0。
limit: >0
consequence: <=0 阻断校验；每回合时间推进时累加并在达标时前进一步
related: pipeline.threat_progression

## failOutcome
stage: arcs
scope: arcs/{dir}/arc.json threats[]
summary: 威胁走完所有步骤时触发的结局 ID，必须属于同一 arc。
limit: 必须是本 arc endings 中的 id
consequence: 走到头时引擎直接写入该结局并把 arc 置 DONE；未知 id 阻断校验；省略时默认 e1
related: fields.arc.ending.id, pipeline.threat_progression

## places
stage: arcs
scope: arcs/{dir}/arc.json threats[]
summary: 可选各步骤发生地点列表；非空时长度必须与 steps 相同。
limit: 空数组或与 steps 等长
consequence: 按当前步骤索引显示威胁地点/提醒；不等长阻断校验
related: fields.arc.threat.steps
