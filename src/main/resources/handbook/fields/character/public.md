# character.public

## id
stage: characters
required: true
scope: characters/<dir>/public.json
summary_zh: 角色唯一 ID（建议 c_ 前缀），必须与 secret.json.id 一致，并与目录名一致。
summary_en: Unique character id (c_ prefix recommended); must equal secret.json.id and the character directory name.
limit_zh: 1–16 字符，仅字母/数字/下划线/连字符
limit_en: 1-16 chars; letters/digits/underscore/hyphen
consequence_zh: 作为 scenario.playerId/party、relations.subject、secret.knownBy、memberships.actorId 的引用目标；匹配 playerId 时 control 必须为 PLAYER
consequence_en: Referenced by scenario.playerId/party, relations.subject, secret.knownBy and memberships.actorId; if it matches playerId, control must be PLAYER
related: fields.character.secret.id, constraints.character_ids, constraints.unique_ids
error: character_missing_id, duplicate_character, id_too_long, invalid_id

## name
stage: characters
required: true
scope: characters/<dir>/public.json
summary_zh: 角色规范名（真实姓名/主名称）。
summary_en: Canonical character name (true/main name).
limit_zh: 非空，≤64 字符
limit_en: Non-empty, ≤64 chars
consequence_zh: 用于角色识别、事件/关系指代与提示词；空/超长阻断校验
consequence_en: Used for identification, event/relation references and prompts; empty/overlong blocks validation
error: character_missing_name, character_name_too_long

## publicName
stage: characters
required: false
scope: characters/<dir>/public.json
summary_zh: 他人在公开场合对角色的称呼；默认等于 name。
summary_en: Name others use publicly for the character; defaults to name.
consequence_zh: 用于公开视图/角色对话称呼；不会隐藏角色真实姓名（真实姓名在 secret.trueName）
consequence_en: Used in public views and dialogue; does not hide the canonical name (true name belongs in secret.trueName)
related: fields.character.secret.trueName, concepts.public_secret

## kind
stage: characters
required: false
scope: characters/<dir>/public.json
summary_zh: Actor 类型；人物角色必须是 INDIVIDUAL（默认值）。
summary_en: Actor kind; human character files must use INDIVIDUAL (the default).
limit_zh: INDIVIDUAL / FACTION / REGION（世界地区/派系由拆分文件创建）
limit_en: INDIVIDUAL / FACTION / REGION (world regions/factions come from split files)
consequence_zh: 正常角色目录只用 INDIVIDUAL；运行时据此判断角色个体行为/角色 Agent 参与
consequence_en: Use INDIVIDUAL for character directories; runtime uses this to treat the actor as an individual character agent participant
related: concepts.character_model
error: invalid_enum

## control
stage: characters
required: true
scope: characters/<dir>/public.json
summary_zh: 控制类型：仅 scenario.playerId 指向的主角为 PLAYER，其余角色为 AI。
summary_en: Control type: only the protagonist referenced by scenario.playerId is PLAYER; all other characters are AI.
limit_zh: PLAYER 或 AI
limit_en: PLAYER or AI
consequence_zh: PLAYER 拥有玩家输入/唯一动态物品栏；AI 参与角色 Agent、议程与态度变化；其他值阻断校验
consequence_en: PLAYER receives player input and has the only dynamic inventory; AI characters run character agents, agendas and attitudes; other values block validation
related: fields.scenario.playerId, constraints.character_ids
error: character_missing_control, character_invalid_control, player_control_invalid

## templates
stage: characters
required: false
scope: characters/<dir>/public.json
summary_zh: 可选：角色绑定的模板 ID 列表，引用 templates/*.json 中的 id。
summary_en: Optional template ids bound to the character, referencing ids in templates/*.json.
limit_zh: 每个元素必须是已有模板 id
limit_en: Each entry must be an existing template id
consequence_zh: 模板提供文化/时代常识与世界观约束并进入角色视角；未知模板阻断校验
consequence_en: Templates provide cultural/era common sense and worldview constraints in character views; unknown ids block validation
related: fields.template.id, constraints.template_usage
error: unknown_template_reference

## data
stage: characters
required: false
scope: characters/<dir>/public.json
summary_zh: 角色公开资料对象（role/regionId/aliases/known/gender/age/appearance/cover）。
summary_en: Public character profile object (role/regionId/aliases/known/gender/age/appearance/cover).
consequence_zh: 进入公开视图与角色/世界上下文；绝不能放秘密或真实身份
consequence_en: Enters public views and character/world context; never put secrets or true identity here
related: fields.character.publicData.role, concepts.public_secret, constraints.character_ids
