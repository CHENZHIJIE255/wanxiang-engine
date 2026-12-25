# character.publicData

## role
stage: characters
required: false
scope: characters/<dir>/public.json data
summary_zh: 公开职业/身份描述（如记者、巡时员）。
summary_en: Public occupation/identity (e.g. reporter, clerk).
consequence_zh: 作为公开视图的角色身份进入提示词与角色扮演；不同于 secret.trueIdentity
consequence_en: Public role shown in prompts/roleplay; distinct from secret.trueIdentity
related: fields.character.secret.trueIdentity, concepts.public_secret

## regionId
stage: characters
required: false
scope: characters/<dir>/public.json data
summary_zh: 可选公开常驻/当前地区 ID，必须存在于 world/regions/*.json。
summary_en: Optional public base/current region id existing in world/regions/*.json.
limit_zh: 必须是已有地区 id 或留空
limit_en: Must be an existing region id or empty
consequence_zh: 角色公开已知所在地区；隐藏真实位置使用 secret.data.regionId；未知地区阻断校验
consequence_en: Publicly known region; use secret.data.regionId for hidden true location; unknown id blocks validation
related: fields.character.secretData.regionId, fields.world.region.id
error: unknown_character_region

## aliases
stage: characters
required: false
scope: characters/<dir>/public.json data
summary_zh: 可选公开别名/称呼列表，帮助叙事与角色识别。
summary_en: Optional public aliases/names used for recognition in narration.
limit_zh: 字符串数组
limit_en: Array of strings
consequence_zh: 作为公开称呼信息进入视图；不替代 secret.trueName 的秘密隔离
consequence_en: Public name variants in views; does not replace secret.trueName isolation

## known
stage: characters
required: false
scope: characters/<dir>/public.json data
summary_zh: 玩家是否已预先知道该角色，默认 false。
summary_en: Whether the player already knows this character, default false.
consequence_zh: true 时角色进入玩家已知角色目录/记录员名单；也可由队伍、关系印象或临时角色自动变为已知
consequence_en: When true the character appears in player-known catalogs/recorder lists; party membership, relation impressions or transient status can also make them known
related: pipeline.character_stage

## gender
stage: characters
required: false
scope: characters/<dir>/public.json data
summary_zh: 角色性别描述，仅角色扮演/展示用。
summary_en: Character gender description for roleplay/display only.
consequence_zh: 不触发引擎机制
consequence_en: No engine mechanics

## age
stage: characters
required: false
scope: characters/<dir>/public.json data
summary_zh: 角色年龄描述，仅角色扮演/展示用。
summary_en: Character age description for roleplay/display only.
consequence_zh: 不触发引擎机制
consequence_en: No engine mechanics

## appearance
stage: characters
required: false
scope: characters/<dir>/public.json data
summary_zh: 公开外貌描述，进入公开视图。
summary_en: Public appearance description shown in public views.
consequence_zh: 用于叙事与角色扮演；隐藏伪装外貌可放 cover.appearance
consequence_en: Used in narration/roleplay; hidden disguise appearance can go in cover.appearance
related: fields.character.cover.appearance

## cover
stage: characters
required: false
scope: characters/<dir>/public.json data
summary_zh: 可选掩护身份对象（卧底/伪装时使用）。
summary_en: Optional cover identity object (for undercover/disguise play).
consequence_zh: 仅作为公开掩护资料展示，不会自动授予玩家秘密；真实身份仍在 secret.trueIdentity
consequence_en: Displays as public cover profile and grants no secrets; true identity stays in secret.trueIdentity
related: fields.character.cover.name, concepts.public_secret
