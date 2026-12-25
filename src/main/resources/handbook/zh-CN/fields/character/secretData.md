## regionId
stage: characters
scope: characters/{dir}/secret.json data
summary: 可选 GM 真相中的角色所在地区 ID；用于隐藏真实位置。
limit: 必须存在于 world/regions/*.json
consequence: 优先/覆盖公开 regionId 作为角色真实所在地区；未知地区阻断校验
related: fields.character.publicData.regionId

## persona
stage: characters
scope: characters/{dir}/secret.json data
summary: 角色人格、背景、说话风格与约束（可 markdown）；非空 persona 是 AI-ready 要求。
limit: 建议 150–700 字有效信息；过长在提示词中截断
consequence: 注入该角色自己的角色扮演提示词与 GM 视角；不得包含该角色不知道的其他秘密；空给 character_persona_missing 警告
related: fields.character.secretData.examples, constraints.character_readiness

## examples
stage: characters
scope: characters/{dir}/secret.json data
summary: 示例台词/行为（推荐）；非空 examples 是 AI-ready 要求。
limit: 建议 ≤450 字，聚焦口吻/态度/知识边界
consequence: 注入角色扮演提示词以稳定口吻；不要放未知秘密；空给 character_examples_missing 警告
related: fields.character.secretData.persona, constraints.character_readiness

## secrets
stage: characters
scope: characters/{dir}/secret.json data
summary: 角色秘密列表（含主角每个人都应非空；空会触发校验警告）。
consequence: 仅本人/knownBy/运行时获知者可见；关键词驱动暴露检测与硬校验；空给 character_secrets_missing 警告
related: fields.character.secretEntry.id, fields.character.secretEntry.keywords, secrets.authorization, constraints.character_readiness

## stats
stage: characters
scope: characters/{dir}/secret.json data
summary: 自由角色属性表（如 hp/stability），仅展示/角色扮演参考，引擎不做数值结算。
limit: 对象 map(string, any)；key 自由，值建议数字
consequence: 随角色数据进入视图；不会自动战斗/检定
related: rules.dynamic_maps

## items
stage: characters
scope: characters/{dir}/secret.json data
summary: 角色物品列表；主角 items 作为新开局/重置的初始物品栏。
consequence: 只有主角有运行时物品栏；其他角色物品为静态资料，交接/交易靠叙事与模型 deltas；主角 count<=0 的物品开局忽略
related: fields.character.item.name, constraints.character_items, pipeline.items_inventory

## abilities
stage: characters
scope: characters/{dir}/secret.json data
summary: 角色能力/技能描述列表。
limit: 字符串数组
consequence: 作为角色资料进入提示词；不绑定自动检定机制

## motives
stage: characters
scope: characters/{dir}/secret.json data
summary: 角色动机对象（ultimate/arc/current）。
consequence: ultimate/current 文本进入角色提示词，影响行为倾向；weight/urgency 为描述性权重
related: fields.character.motives.ultimate, fields.character.motive.text

## constraints
stage: characters
scope: characters/{dir}/secret.json data
summary: 角色行为约束/禁忌列表（不会做的事、知识边界）。
limit: 字符串数组
consequence: 进入角色提示词约束其言行；空会给角色行为稳定性变差，但校验不报错
related: fields.character.secretData.persona

## agenda
stage: characters
scope: characters/{dir}/secret.json data
summary: 角色长期幕后目标与步骤（off-screen agenda）；空会触发校验警告。
consequence: AI 角色不在场且未与主角互动时，按 hoursPerStep 随时间推进步骤并生成幕后事件；PLAYER 主角的 agenda 休眠，转为 AI 后生效
related: fields.character.agenda.hoursPerStep, fields.character.agenda.steps, pipeline.agenda_offscreen
