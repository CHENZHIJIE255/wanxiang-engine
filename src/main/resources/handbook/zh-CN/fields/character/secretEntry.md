## id
stage: characters
scope: characters/{dir}/secret.json data.secrets[]
summary: 秘密唯一 ID（建议 s_ 前缀），全草稿唯一。
limit: 全草稿唯一；建议使用可读的短 ID（如 s_x1），不做 1–16 字符硬限制
consequence: 作为 knownSecretIds 与运行时授权/暴露记录引用；缺失/重复阻断校验
related: constraints.secret_definition, secrets.authorization

## text
stage: characters
scope: characters/{dir}/secret.json data.secrets[]
summary: 秘密正文（剧情相关真实秘密），GM 知道的内容。
limit: 非空；建议具体可验证
consequence: 只对有授权的角色/GM 可见；运行时 learn/hard gate 会检查正文与关键词
related: secrets.authorization, secrets.isolation

## keywords
stage: characters
scope: characters/{dir}/secret.json data.secrets[]
summary: 泄密检测/暴露匹配关键词列表；用于发现谁在文本中说出/暗示该秘密。
limit: 字符串数组；建议 2–5 个有区分度的词（长度≥2）
consequence: 在玩家输入、事实文本和角色公开发言中做归一化匹配（忽略大小写/全半角/标点）；过泛词（如“秘密”“他”）会导致误报暴露；正文长度≥8 也会被匹配
related: secrets.keywords, secrets.exposure, constraints.secret_definition

## knownBy
stage: characters
scope: characters/{dir}/secret.json data.secrets[]
summary: 初始就知道该秘密的角色 ID 列表；至少应包括拥有者本人。
limit: 数组元素必须是已有角色 id；未知 id 阻断校验
consequence: 静态授权来源之一；运行时其他角色还可通过 exposure/learned_secret 获得授权；未列出的角色看不到该秘密
related: secrets.authorization, fields.character.secretEntry.id
