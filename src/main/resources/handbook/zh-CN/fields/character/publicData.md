## role
stage: characters
scope: characters/{dir}/public.json data
summary: 公开职业/身份描述（如记者、巡时员）。
consequence: 作为公开视图的角色身份进入提示词与角色扮演；不同于 secret.trueIdentity
related: fields.character.secret.trueIdentity, concepts.public_secret

## regionId
stage: characters
scope: characters/{dir}/public.json data
summary: 可选公开常驻/当前地区 ID，必须存在于 world/regions/*.json。
limit: 必须是已有地区 id 或留空
consequence: 角色公开已知所在地区；隐藏真实位置使用 secret.data.regionId；未知地区阻断校验
related: fields.character.secretData.regionId, fields.world.region.id

## aliases
stage: characters
scope: characters/{dir}/public.json data
summary: 可选公开别名/称呼列表，帮助叙事与角色识别。
limit: 字符串数组
consequence: 作为公开称呼信息进入视图；不替代 secret.trueName 的秘密隔离

## known
stage: characters
scope: characters/{dir}/public.json data
summary: 玩家是否已预先知道该角色，默认 false。
consequence: true 时角色进入玩家已知角色目录/记录员名单；也可由队伍、关系印象或临时角色自动变为已知
related: pipeline.character_stage

## gender
stage: characters
scope: characters/{dir}/public.json data
summary: 角色性别描述，仅角色扮演/展示用。
consequence: 不触发引擎机制

## age
stage: characters
scope: characters/{dir}/public.json data
summary: 角色年龄描述，仅角色扮演/展示用。
consequence: 不触发引擎机制

## appearance
stage: characters
scope: characters/{dir}/public.json data
summary: 公开外貌描述，进入公开视图。
consequence: 用于叙事与角色扮演；隐藏伪装外貌可放 cover.appearance
related: fields.character.cover.appearance

## cover
stage: characters
scope: characters/{dir}/public.json data
summary: 可选掩护身份对象（卧底/伪装时使用）。
consequence: 仅作为公开掩护资料展示，不会自动授予玩家秘密；真实身份仍在 secret.trueIdentity
related: fields.character.cover.name, concepts.public_secret
