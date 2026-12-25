# secrets

## secrets.authorization
category: secret
title_zh: 秘密授权
title_en: Secret authorization
summary_zh: 一个角色能看到/提及某秘密的来源：自己是拥有者、secret.knownBy 静态名单、运行时 secretKnowledgeLog 学习记录、同回合 exposure.heardBy 临时授权。
summary_en: A character can see/use a secret if they own it, are in secret.knownBy, gained it in runtime secretKnowledgeLog, or heard it via same-turn exposure.heardBy.
consequence_zh: 未授权角色拿不到秘密正文/关键词，也不能在输出中说出；knownBy 只写初始知情者，运行时可学习新秘密
consequence_en: Unauthorized characters never receive secret text/keywords and cannot utter them; knownBy contains initial knowers only; runtime learning grants more
related: fields.character.secretEntry.knownBy, secrets.exposure, secrets.isolation
audience: editor, author

## secrets.exposure
category: secret
title_zh: 秘密暴露检测
title_en: Secret exposure detection
summary_zh: 引擎扫描本回合公开事实文本、玩家行动原文和角色 Agent 公开发言，命中秘密关键词/长正文时生成 exposure，把 heardBy 角色加入授权并记录暴露台账。
summary_en: The engine scans public fact text, player input and public character agent output; keyword/long-text hits create exposures, authorize heardBy characters and log the exposure.
consequence_zh: 玩家行动只有在玩家已获该秘密授权时才视为正式暴露；否则进入未证实 claim。heardBy 只包含能完全感知该来源且不在场排除项中的角色
consequence_en: Player input counts as formal exposure only when the player is already authorized; otherwise it becomes an unverified claim. heardBy includes only characters who fully perceive the source and are not excluded
related: secrets.keywords, secrets.claims, pipeline.fact_visibility
audience: editor, author

## secrets.claims
category: secret
title_zh: 未证实指控
title_en: Unverified claims
summary_zh: 玩家说出自己未获授权的秘密关键词时，不授予任何角色秘密知识，只记录为 unverified claim，供最近回合上下文与角色怀疑/求证。
summary_en: When the player says an unauthorized secret keyword, no character gains secret knowledge; an unverified claim is recorded for recent context and suspicion.
consequence_zh: 角色只能把 claim 当作听到的指控，可怀疑/要求证据，但不能当已确认秘密；claim 随存档快照/回滚，reset 清空
consequence_en: Characters treat a claim as hearsay, may doubt/demand evidence, but not as confirmed knowledge; claims follow save snapshots/rollback and clear on reset
related: secrets.exposure, pipeline.fact_stage
audience: editor, author

## secrets.keywords
category: secret
title_zh: 秘密关键词匹配
title_en: Secret keyword matching
summary_zh: 秘密匹配使用归一化策略：NFKC 全半角归一、忽略标点/空白/零宽字符拆字、大小写忽略；关键词长度至少 2，秘密正文长度至少 8 也会匹配。
summary_en: Secret matching normalizes NFKC width, punctuation/whitespace/zero-width split characters and case; keywords need length ≥2, and secret text length ≥8 is also matched.
consequence_zh: 用有区分度的词（2–5 个），避免“秘密”“他”等泛词导致误报；关键词也会驱动硬拦截与叙事守卫
consequence_en: Use 2-5 distinctive terms and avoid generic words that cause false positives; keywords also drive hard gates and narrative guards
related: fields.character.secretEntry.keywords, secrets.exposure, rules.narrative_guard
audience: editor, author

## secrets.isolation
category: secret
title_zh: 秘密隔离
title_en: Secret isolation
summary_zh: 提示词组装、角色视图、输出门禁与审校多层隔离秘密：未授权角色看不到秘密正文/关键词/真实身份，模型输出含未授权秘密会被硬拦截。
summary_en: Prompt assembly, character views, output gates and reviewers isolate secrets: unauthorized characters see no secret text/keywords/true identity, and outputs leaking them are hard-rejected.
consequence_zh: 作者职责：不要把秘密/未知真相写进公开资料或角色未知的 persona/examples；否则要么泄漏要么触发硬拦截导致回合失败
consequence_en: Author duty: keep secrets/unknown truths out of public data and out of unaware characters' persona/examples or you risk leakage or hard-blocked turns
related: concepts.public_secret, secrets.authorization, fields.character.secretEntry.keywords
audience: editor, author
