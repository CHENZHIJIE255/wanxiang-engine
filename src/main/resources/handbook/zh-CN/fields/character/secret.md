## id
stage: characters
scope: characters/{dir}/secret.json
summary: 角色 ID，必须与 public.json.id 完全一致。
limit: 1–16 字符，仅字母/数字/下划线/连字符
consequence: 不一致阻断校验；与 public id 一起定位角色卡
related: fields.character.public.id, constraints.character_ids

## trueName
stage: characters
scope: characters/{dir}/secret.json
summary: 真实姓名（GM 专用）；省略时运行时回退为 public.name。
consequence: 未识破身份时会被文本清理/校验保护，防止泄露到不该知道者的上下文；写进秘密/角色卡时注意隔离
related: fields.character.public.publicName, concepts.public_secret

## trueIdentity
stage: characters
scope: characters/{dir}/secret.json
summary: 真实身份描述（GM 专用）；可写卧底真实职责/背景。
consequence: 进入角色自己的私密视图与 GM 真相；不进入公开资料
related: fields.character.publicData.role, concepts.public_secret

## data
stage: characters
scope: characters/{dir}/secret.json
summary: 角色私密资料对象（persona/examples/secrets/stats/items/abilities/motives/constraints/agenda/regionId）。
consequence: GM 与角色自身可见；包含秘密与人设，绝不能放进 public.json
related: fields.character.secretData.persona, fields.character.secretData.secrets, concepts.public_secret

## beliefs
stage: characters
scope: characters/{dir}/secret.json
summary: 角色信念列表（2+ 条建议；空会触发校验警告）。
consequence: 进入角色视角作为认知边界与偏见；运行时可由 belief_updates 更新；空给 character_beliefs_missing 警告
related: fields.character.belief.text, constraints.character_readiness
