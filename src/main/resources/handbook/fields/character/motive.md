# character.motive

## text
stage: characters
required: false
scope: characters/<dir>/secret.json data.motives.<tier>
summary_zh: 动机描述文本；ultimate 与 current 文本会进入角色提示词。
summary_en: Motive description; ultimate and current text enter character prompts.
consequence_zh: 写清角色长期追求/当前打算/本段目标，不要写成泛泛形容词
consequence_en: State the long-term drive/current aim/arc goal concretely, not generic adjectives

## weight
stage: characters
required: false
scope: characters/<dir>/secret.json data.motives.<tier>
summary_zh: 动机权重（如 0–100），仅描述性/展示用。
summary_en: Motive weight (e.g. 0–100), descriptive/display only.
limit_zh: 建议 0–100
limit_en: 0-100 recommended
consequence_zh: 引擎不做自动优先级计算
consequence_en: No automatic priority computation

## urgency
stage: characters
required: false
scope: characters/<dir>/secret.json data.motives.<tier>
summary_zh: 动机紧迫度（描述性），用于角色扮演参考。
summary_en: Motive urgency (descriptive) for roleplay reference.
consequence_zh: 不参与自动判定
consequence_en: Not used in automatic rules
