## text
stage: characters
scope: characters/{dir}/secret.json data.motives.{tier}
summary: 动机描述文本；ultimate 与 current 文本会进入角色提示词。
consequence: 写清角色长期追求/当前打算/本段目标，不要写成泛泛形容词

## weight
stage: characters
scope: characters/{dir}/secret.json data.motives.{tier}
summary: 动机权重（如 0–100），仅描述性/展示用。
limit: 建议 0–100
consequence: 引擎不做自动优先级计算

## urgency
stage: characters
scope: characters/{dir}/secret.json data.motives.{tier}
summary: 动机紧迫度（描述性），用于角色扮演参考。
consequence: 不参与自动判定
