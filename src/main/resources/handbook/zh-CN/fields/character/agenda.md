## title
stage: characters
scope: characters/{dir}/secret.json data.agenda
summary: 长期幕后目标标题。
consequence: 展示在角色主线/自我视图中；帮助理解 agenda 主题

## hoursPerStep
stage: characters
scope: characters/{dir}/secret.json data.agenda
summary: 每步所需游戏小时数；未写时运行时默认 2 小时/步。
limit: 若填写必须 >0
consequence: 不在场角色按流逝时间自动推进步骤；<=0 阻断校验；步长过长则长期原地不动
related: fields.character.agenda.steps, pipeline.agenda_offscreen

## steps
stage: characters
scope: characters/{dir}/secret.json data.agenda
summary: agenda 步骤列表（建议 2–5 步）；空会触发 character_agenda_missing 警告。
limit: 字符串或 {summary, detail} 对象数组；运行时最多逐项推进
consequence: 角色不在场时按 hoursPerStep 逐项推进并生成只属于该角色的幕后事件/记忆；在场互动时暂停按时间推进（可由角色 Agent 主动推进 1 步）；PLAYER 角色 agenda 休眠
related: pipeline.agenda_offscreen, constraints.agenda_structure
