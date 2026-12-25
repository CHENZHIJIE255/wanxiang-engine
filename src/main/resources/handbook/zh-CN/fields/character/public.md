## id
stage: characters
scope: characters/{dir}/public.json
summary: 角色唯一 ID（建议 c_ 前缀），必须与 secret.json.id 一致，并与目录名一致。
consequence: 作为 scenario.playerId/party、relations.subject、secret.knownBy、memberships.actorId 的引用目标；匹配 playerId 时 control 必须为 PLAYER
related: fields.character.secret.id, constraints.character_ids, constraints.unique_ids

## name
stage: characters
scope: characters/{dir}/public.json
summary: 角色规范名（真实姓名/主名称）。
consequence: 用于角色识别、事件/关系指代与提示词；空/超长阻断校验

## publicName
stage: characters
scope: characters/{dir}/public.json
summary: 他人在公开场合对角色的称呼；默认等于 name。
consequence: 用于公开视图/角色对话称呼；不会隐藏角色真实姓名（真实姓名在 secret.trueName）
related: fields.character.secret.trueName, concepts.public_secret

## kind
stage: characters
scope: characters/{dir}/public.json
summary: Actor 类型；人物角色必须是 INDIVIDUAL（默认值）。
consequence: 正常角色目录只用 INDIVIDUAL；运行时据此判断角色个体行为/角色 Agent 参与
related: concepts.character_model

## control
stage: characters
scope: characters/{dir}/public.json
summary: 控制类型：仅 scenario.playerId 指向的主角为 PLAYER，其余角色为 AI。
consequence: PLAYER 拥有玩家输入/唯一动态物品栏；AI 参与角色 Agent、议程与态度变化；其他值阻断校验
related: fields.scenario.playerId, constraints.character_ids

## templates
stage: characters
scope: characters/{dir}/public.json
summary: 可选：角色绑定的模板 ID 列表，引用 templates/*.json 中的 id。
limit: 每个元素必须是已有模板 id
consequence: 模板提供文化/时代常识与世界观约束并进入角色视角；未知模板阻断校验
related: fields.template.id, constraints.template_usage

## data
stage: characters
scope: characters/{dir}/public.json
summary: 角色公开资料对象（role/regionId/aliases/known/gender/age/appearance/cover）。
consequence: 进入公开视图与角色/世界上下文；绝不能放秘密或真实身份
related: fields.character.publicData.role, concepts.public_secret, constraints.character_ids
