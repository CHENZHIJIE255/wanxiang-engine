# character.relation

## source
stage: characters
required: false
scope: characters/<dir>/relations.jsonl line
summary_zh: 关系记录来源标记；种子关系通常写 seed。
summary_en: Relation record source marker; seed records normally use "seed".
consequence_zh: 静态种子可省略；运行时日志会写事件/生成来源；不会触发额外校验
consequence_en: Optional in static seeds; runtime logs use event/source ids; no extra validation

## observer
stage: characters
required: false
scope: characters/<dir>/relations.jsonl line
summary_zh: 观察者角色 ID（关系所属角色）；种子关系应写本角色 id。
summary_en: Observer character id (the owning character); seeds should use this character's id.
limit_zh: 建议使用本角色 id；只有 subject 会被运行时校验引用存在
limit_en: Use the owning character id; runtime validation checks subject existence, not observer
consequence_zh: 决定这条关系写入谁的关系/印象种子；解析时按 observer 折叠
consequence_en: Determines whose relation/impression seed this line feeds; impressions fold lines by observer
related: constraints.relation_seeds

## subject
stage: characters
required: false
scope: characters/<dir>/relations.jsonl line
summary_zh: 关系对象角色 ID；必须指向已有角色。
summary_en: Subject character id; must reference an existing character.
consequence_zh: 未知角色阻断校验；用于生成印象条目与角色上下文
consequence_en: Unknown ids block validation; used to build impression entries and character context
related: constraints.relation_seeds
error: unknown_relation_target

## topic
stage: characters
required: false
scope: characters/<dir>/relations.jsonl line
summary_zh: 关系主题：about_other / attitude / reconcile / conflict / other_knows_me / learned_secret / correction 等。
summary_en: Relation topic: about_other / attitude / reconcile / conflict / other_knows_me / learned_secret / correction, etc.
consequence_zh: 按出现顺序折叠进印象摘要/态度/keyEvents；reconcile/conflict/importance>=0.8 视为关键事件
consequence_en: Folds in order into impression summary/attitude/keyEvents; reconcile/conflict/high-importance count as key events

## knownAs
stage: characters
required: false
scope: characters/<dir>/relations.jsonl line
summary_zh: 观察者对角色的称呼/印象名。
summary_en: How the observer refers to the subject.
consequence_zh: 进入印象的 knownAs 与角色对话视角；不改变角色真名
consequence_en: Stored as impression knownAs for dialogue perspective; does not change true name

## knowsIdentity
stage: characters
required: false
scope: characters/<dir>/relations.jsonl line
summary_zh: 观察者是否已识破/知道对方真实身份（布尔）。
summary_en: Whether the observer knows the subject's true identity (boolean).
consequence_zh: 用于 player-known 角色判断与隐藏身份对话；不自动授予秘密授权
consequence_en: Used for player-known catalog checks and secret identity dialogue; does not grant secret authorization
related: secrets.authorization

## knownSecretIds
stage: characters
required: false
scope: characters/<dir>/relations.jsonl line
summary_zh: 观察者知道的对方秘密 ID 列表（种子印象记录）。
summary_en: Secret ids of the subject the observer knows (seed impression record).
limit_zh: 字符串数组
limit_en: Array of strings
consequence_zh: 进入印象的 knowsSecretIds；不替代运行时 secretKnowledgeLog 正式授权（授权仍由秘密系统决定）
consequence_en: Stored in impression knowsSecretIds; does not replace runtime secretKnowledgeLog authorization
related: secrets.authorization

## attitude
stage: characters
required: false
scope: characters/<dir>/relations.jsonl line
summary_zh: 观察者对 subject 的态度标签（neutral/wary/friendly/trusted/hostile/afraid/suspicious 等）。
summary_en: Observer attitude label toward subject (neutral/wary/friendly/trusted/hostile/afraid/suspicious, etc.).
consequence_zh: 进入印象态度，影响角色对待方式；seed 关系通常写 neutral/明确标签
consequence_en: Stored as impression attitude and shapes roleplay; seeds usually use neutral or explicit labels

## text
stage: characters
required: false
scope: characters/<dir>/relations.jsonl line
summary_zh: 关系/印象摘要文本。
summary_en: Relation/impression summary text.
consequence_zh: 进入印象摘要与角色上下文；other_knows_me 主题不改写总摘要
consequence_en: Enters impression summary and character context; other_knows_me lines do not rewrite the overall summary

## how
stage: characters
required: false
scope: characters/<dir>/relations.jsonl line
summary_zh: 关系来源/原因说明（为什么这样看对方）。
summary_en: Reason/source explanation for the relation.
consequence_zh: 优先于 text 用作印象摘要；也记录 keyEvent.how
consequence_en: Preferred over text as impression summary; also stored in keyEvent.how
