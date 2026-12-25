## ultimate
stage: characters
scope: characters/{dir}/secret.json data.motives
summary: 终极/长期动机对象。
consequence: text 进入角色提示词，稳定角色长期行为
related: fields.character.motive.text

## arc
stage: characters
scope: characters/{dir}/secret.json data.motives
summary: 当前故事弧/阶段动机对象。
consequence: 作为角色阶段目标参考

## current
stage: characters
scope: characters/{dir}/secret.json data.motives
summary: 当下短期动机对象。
consequence: text 进入角色提示词，影响本回合反应/选择
