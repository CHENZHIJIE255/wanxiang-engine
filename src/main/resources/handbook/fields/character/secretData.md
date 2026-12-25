# character.secretData

## regionId
stage: characters
required: false
scope: characters/<dir>/secret.json data
summary_zh: 可选 GM 真相中的角色所在地区 ID；用于隐藏真实位置。
summary_en: Optional true region id in GM truth, for hidden location.
limit_zh: 必须存在于 world/regions/*.json
limit_en: Must exist in world/regions/*.json
consequence_zh: 优先/覆盖公开 regionId 作为角色真实所在地区；未知地区阻断校验
consequence_en: Represents the character's true region overriding public regionId; unknown id blocks validation
related: fields.character.publicData.regionId
error: unknown_character_region

## persona
stage: characters
required: false
scope: characters/<dir>/secret.json data
summary_zh: 角色人格、背景、说话风格与约束（可 markdown）；非空 persona 是 AI-ready 要求。
summary_en: Personality, background, voice and constraints (markdown allowed); non-empty is part of AI-ready card guidance.
limit_zh: 建议 150–700 字有效信息；过长在提示词中截断
limit_en: Keep concise; prompt views truncate long text around 700 chars
consequence_zh: 注入该角色自己的角色扮演提示词与 GM 视角；不得包含该角色不知道的其他秘密；空给 character_persona_missing 警告
consequence_en: Injected into the character's own roleplay prompt and GM view; never include secrets the character doesn't know; empty warns character_persona_missing
related: fields.character.secretData.examples, constraints.character_readiness
error: character_persona_missing

## examples
stage: characters
required: false
scope: characters/<dir>/secret.json data
summary_zh: 示例台词/行为（推荐）；非空 examples 是 AI-ready 要求。
summary_en: Example lines/behavior (recommended); non-empty is part of AI-ready guidance.
limit_zh: 建议 ≤450 字，聚焦口吻/态度/知识边界
limit_en: Keep ≤450 chars focused on voice/attitude/knowledge limits
consequence_zh: 注入角色扮演提示词以稳定口吻；不要放未知秘密；空给 character_examples_missing 警告
consequence_en: Injected into roleplay prompts to stabilize voice; never include unknown secrets; empty warns character_examples_missing
related: fields.character.secretData.persona, constraints.character_readiness
error: character_examples_missing

## secrets
stage: characters
required: true
scope: characters/<dir>/secret.json data
summary_zh: 角色秘密列表（含主角每个人都应非空；空会触发校验警告）。
summary_en: Character secret list (even the protagonist should have some; empty triggers a validation warning).
consequence_zh: 仅本人/knownBy/运行时获知者可见；关键词驱动暴露检测与硬校验；空给 character_secrets_missing 警告
consequence_en: Visible to owner, knownBy and runtime-authorized characters; keywords drive exposure detection and hard gates; empty warns character_secrets_missing
related: fields.character.secretEntry.id, fields.character.secretEntry.keywords, secrets.authorization, constraints.character_readiness
error: character_secrets_missing, duplicate_secret, secret_missing_id, secret_missing_text

## stats
stage: characters
required: false
scope: characters/<dir>/secret.json data
summary_zh: 自由角色属性表（如 hp/stability），仅展示/角色扮演参考，引擎不做数值结算。
summary_en: Free-form character stats map (e.g. hp/stability) for display/roleplay; no engine calculations.
limit_zh: 对象 map<string,any>；key 自由，值建议数字
limit_en: Object map<string,any>; arbitrary keys, numeric values recommended
consequence_zh: 随角色数据进入视图；不会自动战斗/检定
consequence_en: Included in character data views; no automatic combat/checks
related: rules.dynamic_maps

## items
stage: characters
required: false
scope: characters/<dir>/secret.json data
summary_zh: 角色物品列表；主角 items 作为新开局/重置的初始物品栏。
summary_en: Character items; the protagonist's items become the initial inventory on new game/reset.
consequence_zh: 只有主角有运行时物品栏；其他角色物品为静态资料，交接/交易靠叙事与模型 deltas；主角 count<=0 的物品开局忽略
consequence_en: Only the protagonist has runtime inventory; other characters' items are static reference; handoffs use narrative/deltas; protagonist items with count<=0 are skipped at start
related: fields.character.item.name, constraints.character_items, pipeline.items_inventory

## abilities
stage: characters
required: false
scope: characters/<dir>/secret.json data
summary_zh: 角色能力/技能描述列表。
summary_en: Character abilities/skills list.
limit_zh: 字符串数组
limit_en: Array of strings
consequence_zh: 作为角色资料进入提示词；不绑定自动检定机制
consequence_en: Reference data in character prompts; no automatic check mechanics

## motives
stage: characters
required: false
scope: characters/<dir>/secret.json data
summary_zh: 角色动机对象（ultimate/arc/current）。
summary_en: Character motives object (ultimate/arc/current).
consequence_zh: ultimate/current 文本进入角色提示词，影响行为倾向；weight/urgency 为描述性权重
consequence_en: ultimate/current text enters character prompts to steer behavior; weight/urgency are descriptive weights
related: fields.character.motives.ultimate, fields.character.motive.text

## constraints
stage: characters
required: false
scope: characters/<dir>/secret.json data
summary_zh: 角色行为约束/禁忌列表（不会做的事、知识边界）。
summary_en: Character behavioral constraints (taboos, knowledge limits).
limit_zh: 字符串数组
limit_en: Array of strings
consequence_zh: 进入角色提示词约束其言行；空会给角色行为稳定性变差，但校验不报错
consequence_en: Injected into character prompts to constrain behavior; empty reduces voice stability without a validation error
related: fields.character.secretData.persona

## agenda
stage: characters
required: false
scope: characters/<dir>/secret.json data
summary_zh: 角色长期幕后目标与步骤（off-screen agenda）；空会触发校验警告。
summary_en: Character long-term off-screen agenda and steps; empty triggers a validation warning.
consequence_zh: AI 角色不在场且未与主角互动时，按 hoursPerStep 随时间推进步骤并生成幕后事件；PLAYER 主角的 agenda 休眠，转为 AI 后生效
consequence_en: For AI characters off-screen/not engaged, steps advance over time by hoursPerStep and create off-screen events; the PLAYER protagonist's agenda is dormant until replaced by AI
related: fields.character.agenda.hoursPerStep, fields.character.agenda.steps, pipeline.agenda_offscreen
error: character_agenda_missing, invalid_agenda_hours
