## rules.unknown_fields
category: rule
title: 未知字段规则
summary: 引擎模型字段固定且类型化；任意位置出现未定义 key 会报 unknown_field 并阻断校验，且这些字段不会被序列化进运行时。
consequence: 作者自定义资料统一放固定 extra 对象；位置外拼错字段不会被静默吞掉
related: fields.extensible.extra, constraints.extra_extension
audience: editor, author

## rules.dynamic_maps
category: rule
title: 动态键 Map
summary: 部分固定字段本身就是作者自定义键的 map：effects.flags/affinity、docs.regions/factions/items、stats、template.data.values；它们的 key/value 类型已固定。
consequence: flags key=flag 名，value=boolean；affinity key=角色名/id，value=number；docs key=已有 id/物品 key，value=路径；stats/values 自由键值但引擎不计算
related: fields.world.anchorEffects.flags, fields.world.anchorEffects.affinity, fields.world.docs.regions, fields.character.secretData.stats, fields.template.data.values
audience: editor, author

## rules.file_limits
category: rule
title: 文件限制
summary: 只允许 .json/.jsonl/.md/.txt；JSON 必须合法 UTF-8，无注释/markdown 围栏/尾随逗号；单 JSON ≤2MB，文本 ≤1MB；路径不得逃出草稿根目录。
related: concepts.package
audience: editor, author

## rules.id_format
category: rule
title: ID 格式
summary: 世界事实/模板/角色/支线/节点/线索/锚点等 ID 需 1–16 字符，只能字母、数字、下划线、连字符；name/title ≤64，事实正文 ≤1024，线索正文 ≤512。
related: constraints.unique_ids, constraints.world_split_files
audience: editor, author

## rules.runtime_fields_forbidden
category: rule
title: 禁止静态写运行时字段
summary: scheduled_events、anchorsFired、actorGoals、pendingProposals、privateMessages、secretClaims、sideQuests、gates 等由运行时拥有；静态草稿写入会被 unknown_field 拒绝。
consequence: 静态剧本只写种子和规则；运行时 AI 通过 deltas 提交提案，由引擎校验后写入
related: fields.extensible.extra, concepts.static_runtime
audience: editor, author

## rules.currency_items
category: rule
title: 货币与物品
summary: 货币没有独立钱包：用普通可堆叠物品表示（统一物品名 + 整数 count），deltas.items 按名称增减；只有主角有动态物品栏。
consequence: 物价、货币用法写进地区文档/commonKnowledge 与剧本简介或 promptExtras；NPC 物品是静态资料，交易/交接由叙事与模型 deltas 表达
related: fields.character.item.name, fields.character.item.count, pipeline.items_inventory, rules.items_inventory
audience: editor, author

## rules.items_inventory
category: rule
title: 物品栏规则
summary: 主角初始物品栏来自主角 secret.items 中 count>0 的条目（同名合并）；运行时只通过主角侧物品名/count/worldItem 调整；物品文档经 worldItem 关联 docs.items。
consequence: 物品扣到 0 或以下会被移除；NPC 不能有隐藏物品栏谜题；worldItem 必须存在（否则校验报 unknown_world_item）
related: fields.character.secretData.items, fields.world.docs.items, fields.world.itemEffect.worldItem
audience: editor, author

## rules.ending_rules
category: rule
title: 结局规则
summary: 结局规则由 flag/npc/threat 原语组成；每条规则至少一个原语；match=all 全部规则满足，any 任一满足；结局按数组顺序评估，首个匹配生效。
consequence: flag 可带 equals 和 evidenceAll/evidenceAny；npc 用 in 列表；threat 用 completed；规则对象是强类型 EndingRuleDef，未知字段被拒
related: fields.arc.ending.rules, pipeline.ending_resolution, rules.evidence_rules
audience: editor, author

## rules.evidence_rules
category: rule
title: 证据规则
summary: evidenceAll 是关键词组数组（每组至少一个命中）；evidenceAny 是关键词数组（任一命中）；两者同时出现都要满足；没有 evidence 的 flag 规则默认信任 flag。
consequence: 模型写入的结局 flag 若声明的证据未命中本回合证据文本，会被引擎过滤；advanceAnyKeywords 也会从叙事/事实/事件匹配（排除同分句否定）
related: fields.arc.endingRule.evidenceAll, fields.arc.endingRule.evidenceAny, fields.arc.node.advanceAnyKeywords, pipeline.apply_stage
audience: editor, author

## rules.narrative_guard
category: rule
title: 叙事文本守卫
summary: 叙事层与文本清理会对未锁定事实/秘密/真名做归一化关键词检查，命中后硬拦截并重试/重写，防止提前泄漏。
consequence: 作者提供 keywords 能决定拦截是否精准；泛词导致误拦截，缺失 keywords 的锁定事实用全文匹配（很难命中但容易漏写内容）
related: pipeline.locked_facts, fields.world.fact.keywords, secrets.keywords
audience: editor, author

## rules.prompt_extras
category: rule
title: promptExtras 扩展提示词
summary: scenario.promptExtras 只能包含 facts/character_agent/narrative/state/review/summarize 六个字段，值为草稿内已有文本文件相对路径（≤1MB）。
consequence: 运行时追加在对应阶段提示词末尾的 scenario_extras priority="lower" 中，不能覆盖核心规则；未知阶段键会报 unknown_field
related: fields.scenario.promptExtras, constraints.prompt_extras_structure
audience: editor, author

## rules.language
category: rule
title: 语言规则
summary: scenario.language 只能是 zh-CN 或 en，决定运行时提示词与部分引擎文案语言；创作目标语言由编辑器草稿语言决定。
related: fields.scenario.language
audience: editor, author
