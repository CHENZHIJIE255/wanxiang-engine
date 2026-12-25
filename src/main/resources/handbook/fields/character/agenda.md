# character.agenda

## title
stage: characters
required: false
scope: characters/<dir>/secret.json data.agenda
summary_zh: 长期幕后目标标题。
summary_en: Long-term off-screen goal title.
consequence_zh: 展示在角色主线/自我视图中；帮助理解 agenda 主题
consequence_en: Shown in the character's agenda/self view; summarizes the theme

## hoursPerStep
stage: characters
required: false
scope: characters/<dir>/secret.json data.agenda
summary_zh: 每步所需游戏小时数；未写时运行时默认 2 小时/步。
summary_en: Game hours per agenda step; defaults to 2 hours/step at runtime when omitted.
limit_zh: 若填写必须 >0
limit_en: Must be >0 when present
consequence_zh: 不在场角色按流逝时间自动推进步骤；<=0 阻断校验；步长过长则长期原地不动
consequence_en: Off-screen characters advance by elapsed game time; <=0 blocks validation; too large keeps them static
related: fields.character.agenda.steps, pipeline.agenda_offscreen
error: invalid_agenda_hours

## steps
stage: characters
required: false
scope: characters/<dir>/secret.json data.agenda
summary_zh: agenda 步骤列表（建议 2–5 步）；空会触发 character_agenda_missing 警告。
summary_en: Agenda steps (2-5 recommended); empty triggers character_agenda_missing warning.
limit_zh: 字符串或 {summary, detail} 对象数组；运行时最多逐项推进
limit_en: Array of strings or {summary, detail} objects; advanced in order at runtime
consequence_zh: 角色不在场时按 hoursPerStep 逐项推进并生成只属于该角色的幕后事件/记忆；在场互动时暂停按时间推进（可由角色 Agent 主动推进 1 步）；PLAYER 角色 agenda 休眠
consequence_en: Advances off-screen by hoursPerStep creating character-only off-screen events/memories; pauses while engaged (an agent may advance one step); PLAYER agenda is dormant
related: pipeline.agenda_offscreen, constraints.agenda_structure
error: character_agenda_missing
