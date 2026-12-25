# character.secret

## id
stage: characters
required: true
scope: characters/<dir>/secret.json
summary_zh: 角色 ID，必须与 public.json.id 完全一致。
summary_en: Character id; must exactly equal public.json.id.
limit_zh: 1–16 字符，仅字母/数字/下划线/连字符
limit_en: 1-16 chars; letters/digits/underscore/hyphen
consequence_zh: 不一致阻断校验；与 public id 一起定位角色卡
consequence_en: Mismatch blocks validation; identifies the character alongside public id
related: fields.character.public.id, constraints.character_ids
error: character_id_mismatch

## trueName
stage: characters
required: false
scope: characters/<dir>/secret.json
summary_zh: 真实姓名（GM 专用）；省略时运行时回退为 public.name。
summary_en: True name (GM-only); falls back to public.name at runtime when omitted.
consequence_zh: 未识破身份时会被文本清理/校验保护，防止泄露到不该知道者的上下文；写进秘密/角色卡时注意隔离
consequence_en: Protected from leaking into unaware characters' context; respect isolation in prompts and secrets
related: fields.character.public.publicName, concepts.public_secret

## trueIdentity
stage: characters
required: false
scope: characters/<dir>/secret.json
summary_zh: 真实身份描述（GM 专用）；可写卧底真实职责/背景。
summary_en: True identity description (GM-only), e.g. undercover role/background.
consequence_zh: 进入角色自己的私密视图与 GM 真相；不进入公开资料
consequence_en: Visible in the character's private view and GM truth, not in public profile
related: fields.character.publicData.role, concepts.public_secret

## data
stage: characters
required: false
scope: characters/<dir>/secret.json
summary_zh: 角色私密资料对象（persona/examples/secrets/stats/items/abilities/motives/constraints/agenda/regionId）。
summary_en: Private character profile (persona/examples/secrets/stats/items/abilities/motives/constraints/agenda/regionId).
consequence_zh: GM 与角色自身可见；包含秘密与人设，绝不能放进 public.json
consequence_en: GM and character-self only; holds secrets/persona and must never be placed in public.json
related: fields.character.secretData.persona, fields.character.secretData.secrets, concepts.public_secret

## beliefs
stage: characters
required: false
scope: characters/<dir>/secret.json
summary_zh: 角色信念列表（2+ 条建议；空会触发校验警告）。
summary_en: Character beliefs (2+ recommended; empty triggers a validation warning).
consequence_zh: 进入角色视角作为认知边界与偏见；运行时可由 belief_updates 更新；空给 character_beliefs_missing 警告
consequence_en: Included in character views as knowledge boundaries/biases; runtime can update via belief_updates; empty warns character_beliefs_missing
related: fields.character.belief.text, constraints.character_readiness
error: character_beliefs_missing
