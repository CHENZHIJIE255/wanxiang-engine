## secrets.authorization
category: secret
title: 秘密授权
summary: 一个角色能看到/提及某秘密的来源：自己是拥有者、secret.knownBy 静态名单、运行时 secretKnowledgeLog 学习记录、同回合 exposure.heardBy 临时授权。
consequence: 未授权角色拿不到秘密正文/关键词，也不能在输出中说出；knownBy 只写初始知情者，运行时可学习新秘密
related: fields.character.secretEntry.knownBy, secrets.exposure, secrets.isolation
audience: editor, author

## secrets.exposure
category: secret
title: 秘密暴露检测
summary: 引擎扫描本回合公开事实文本、玩家行动原文和角色 Agent 公开发言，命中秘密关键词/长正文时生成 exposure，把 heardBy 角色加入授权并记录暴露台账。
consequence: 玩家行动只有在玩家已获该秘密授权时才视为正式暴露；否则进入未证实 claim。heardBy 只包含能完全感知该来源且不在场排除项中的角色
related: secrets.keywords, secrets.claims, pipeline.fact_visibility
audience: editor, author

## secrets.claims
category: secret
title: 未证实指控
summary: 玩家说出自己未获授权的秘密关键词时，不授予任何角色秘密知识，只记录为 unverified claim，供最近回合上下文与角色怀疑/求证。
consequence: 角色只能把 claim 当作听到的指控，可怀疑/要求证据，但不能当已确认秘密；claim 随存档快照/回滚，reset 清空
related: secrets.exposure, pipeline.fact_stage
audience: editor, author

## secrets.keywords
category: secret
title: 秘密关键词匹配
summary: 秘密匹配使用归一化策略：NFKC 全半角归一、忽略标点/空白/零宽字符拆字、大小写忽略；关键词长度至少 2，秘密正文长度至少 8 也会匹配。
consequence: 用有区分度的词（2–5 个），避免“秘密”“他”等泛词导致误报；关键词也会驱动硬拦截与叙事守卫
related: fields.character.secretEntry.keywords, secrets.exposure, rules.narrative_guard
audience: editor, author

## secrets.isolation
category: secret
title: 秘密隔离
summary: 提示词组装、角色视图、输出门禁与审校多层隔离秘密：未授权角色看不到秘密正文/关键词/真实身份，模型输出含未授权秘密会被硬拦截。
consequence: 作者职责：不要把秘密/未知真相写进公开资料或角色未知的 persona/examples；否则要么泄漏要么触发硬拦截导致回合失败
related: concepts.public_secret, secrets.authorization, fields.character.secretEntry.keywords
audience: editor, author
