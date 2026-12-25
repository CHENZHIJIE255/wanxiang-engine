# character.secretEntry

## id
stage: characters
required: true
scope: characters/<dir>/secret.json data.secrets[]
summary_zh: 秘密唯一 ID（建议 s_ 前缀），全草稿唯一。
summary_en: Unique secret id (s_ prefix recommended), unique across the draft.
limit_zh: 1–16 字符，仅字母/数字/下划线/连字符
limit_en: 1-16 chars; letters/digits/underscore/hyphen
consequence_zh: 作为 knownSecretIds 与运行时授权/暴露记录引用；缺失/重复阻断校验
consequence_en: Referenced by knownSecretIds and runtime authorization/exposure logs; missing/duplicate blocks validation
related: constraints.secret_definition, secrets.authorization
error: secret_missing_id, duplicate_secret, id_too_long, invalid_id

## text
stage: characters
required: true
scope: characters/<dir>/secret.json data.secrets[]
summary_zh: 秘密正文（剧情相关真实秘密），GM 知道的内容。
summary_en: Secret text (plot-relevant truth known to the GM).
limit_zh: 非空；建议具体可验证
limit_en: Non-empty; concrete and verifiable
consequence_zh: 只对有授权的角色/GM 可见；运行时 learn/hard gate 会检查正文与关键词
consequence_en: Visible only to authorized characters/GM; runtime learning/hard gates inspect text and keywords
related: secrets.authorization, secrets.isolation
error: secret_missing_text

## keywords
stage: characters
required: false
scope: characters/<dir>/secret.json data.secrets[]
summary_zh: 泄密检测/暴露匹配关键词列表；用于发现谁在文本中说出/暗示该秘密。
summary_en: Keywords for leak detection/exposure matching when text reveals the secret.
limit_zh: 字符串数组；建议 2–5 个有区分度的词（长度≥2）
limit_en: Array of strings; 2-5 distinctive terms of length ≥2 recommended
consequence_zh: 在玩家输入、事实文本和角色公开发言中做归一化匹配（忽略大小写/全半角/标点）；过泛词（如“秘密”“他”）会导致误报暴露；正文长度≥8 也会被匹配
consequence_en: Normalized matching (case/full-width/punctuation-insensitive) on player input, fact text and public agent output; generic words cause false exposure; secret text of length ≥8 is also matched
related: secrets.keywords, secrets.exposure, constraints.secret_definition

## knownBy
stage: characters
required: false
scope: characters/<dir>/secret.json data.secrets[]
summary_zh: 初始就知道该秘密的角色 ID 列表；至少应包括拥有者本人。
summary_en: Character ids who know this secret initially; should include the owner.
limit_zh: 数组元素必须是已有角色 id；未知 id 阻断校验
limit_en: Entries must be existing character ids; unknown ids block validation
consequence_zh: 静态授权来源之一；运行时其他角色还可通过 exposure/learned_secret 获得授权；未列出的角色看不到该秘密
consequence_en: One static authorization source; others may gain access via exposure/learned_secret; unlisted characters cannot see it
related: secrets.authorization, fields.character.secretEntry.id
error: unknown_secret_known_by
