# character.motives

## ultimate
stage: characters
required: false
scope: characters/<dir>/secret.json data.motives
summary_zh: 终极/长期动机对象。
summary_en: Ultimate/long-term motive object.
consequence_zh: text 进入角色提示词，稳定角色长期行为
consequence_en: text enters character prompts to stabilize long-term behavior
related: fields.character.motive.text

## arc
stage: characters
required: false
scope: characters/<dir>/secret.json data.motives
summary_zh: 当前故事弧/阶段动机对象。
summary_en: Current story-arc/stage motive object.
consequence_zh: 作为角色阶段目标参考
consequence_en: Reference for current arc goals

## current
stage: characters
required: false
scope: characters/<dir>/secret.json data.motives
summary_zh: 当下短期动机对象。
summary_en: Immediate/current motive object.
consequence_zh: text 进入角色提示词，影响本回合反应/选择
consequence_en: text enters character prompts and steers this turn's reactions
