## source
stage: characters
scope: characters/{dir}/relations.jsonl line
summary: 关系记录来源标记；种子关系通常写 seed。
consequence: 静态种子可省略；运行时日志会写事件/生成来源；不会触发额外校验

## observer
stage: characters
scope: characters/{dir}/relations.jsonl line
summary: 观察者角色 ID（关系所属角色）；种子关系应写本角色 id。
limit: 建议使用本角色 id；只有 subject 会被运行时校验引用存在
consequence: 决定这条关系写入谁的关系/印象种子；解析时按 observer 折叠
related: constraints.relation_seeds

## subject
stage: characters
scope: characters/{dir}/relations.jsonl line
summary: 关系对象角色 ID；必须指向已有角色。
consequence: 未知角色阻断校验；用于生成印象条目与角色上下文
related: constraints.relation_seeds

## topic
stage: characters
scope: characters/{dir}/relations.jsonl line
summary: 关系主题：about_other / attitude / reconcile / conflict / other_knows_me / learned_secret / correction 等。
consequence: 按出现顺序折叠进印象摘要/态度/keyEvents；reconcile/conflict/importance>=0.8 视为关键事件

## knownAs
stage: characters
scope: characters/{dir}/relations.jsonl line
summary: 观察者对角色的称呼/印象名。
consequence: 进入印象的 knownAs 与角色对话视角；不改变角色真名

## knowsIdentity
stage: characters
scope: characters/{dir}/relations.jsonl line
summary: 观察者是否已识破/知道对方真实身份（布尔）。
consequence: 用于 player-known 角色判断与隐藏身份对话；不自动授予秘密授权
related: secrets.authorization

## knownSecretIds
stage: characters
scope: characters/{dir}/relations.jsonl line
summary: 观察者知道的对方秘密 ID 列表（种子印象记录）。
limit: 字符串数组
consequence: 进入印象的 knowsSecretIds；不替代运行时 secretKnowledgeLog 正式授权（授权仍由秘密系统决定）
related: secrets.authorization

## attitude
stage: characters
scope: characters/{dir}/relations.jsonl line
summary: 观察者对 subject 的态度标签（neutral/wary/friendly/trusted/hostile/afraid/suspicious 等）。
consequence: 进入印象态度，影响角色对待方式；seed 关系通常写 neutral/明确标签

## text
stage: characters
scope: characters/{dir}/relations.jsonl line
summary: 关系/印象摘要文本。
consequence: 进入印象摘要与角色上下文；other_knows_me 主题不改写总摘要

## how
stage: characters
scope: characters/{dir}/relations.jsonl line
summary: 关系来源/原因说明（为什么这样看对方）。
consequence: 优先于 text 用作印象摘要；也记录 keyEvent.how
