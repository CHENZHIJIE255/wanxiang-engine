# rules

## rules.unknown_fields
category: rule
title_zh: 未知字段规则
title_en: Unknown field rule
summary_zh: 引擎模型字段固定且类型化；任意位置出现未定义 key 会报 unknown_field 并阻断校验，且这些字段不会被序列化进运行时。
summary_en: Engine model fields are fixed and typed; an undefined key anywhere reports unknown_field and blocks validation, and is never serialized into runtime.
consequence_zh: 作者自定义资料统一放固定 extra 对象；位置外拼错字段不会被静默吞掉
consequence_en: Put author metadata in the fixed extra object; typos outside it are never silently swallowed
related: fields.extensible.extra, constraints.extra_extension
error: unknown_field
audience: editor, author

## rules.dynamic_maps
category: rule
title_zh: 动态键 Map
title_en: Dynamic-key maps
summary_zh: 部分固定字段本身就是作者自定义键的 map：effects.flags/affinity、docs.regions/factions/items、stats、template.data.values；它们的 key/value 类型已固定。
summary_en: Some fixed fields are maps with author-defined keys: effects.flags/affinity, docs.regions/factions/items, stats, template.data.values; key/value types are typed.
consequence_zh: flags key=flag 名，value=boolean；affinity key=角色名/id，value=number；docs key=已有 id/物品 key，value=路径；stats/values 自由键值但引擎不计算
consequence_en: flags key=flag name, value=boolean; affinity key=character name/id, value=number; docs key=existing id/item key, value=path; stats/values arbitrary but uncomputed
related: fields.world.anchorEffects.flags, fields.world.anchorEffects.affinity, fields.world.docs.regions, fields.character.secretData.stats, fields.template.data.values
audience: editor, author

## rules.file_limits
category: rule
title_zh: 文件限制
title_en: File limits
summary_zh: 只允许 .json/.jsonl/.md/.txt；JSON 必须合法 UTF-8，无注释/markdown 围栏/尾随逗号；单 JSON ≤2MB，文本 ≤1MB；路径不得逃出草稿根目录。
summary_en: Only .json/.jsonl/.md/.txt files; JSON must be valid UTF-8 with no comments/markdown fences/trailing commas; JSON ≤2MB, text ≤1MB; paths must not escape draft root.
related: concepts.package
error: file_too_large, path_escape, parse_error, missing_file, missing_manifest, missing_root
audience: editor, author

## rules.id_format
category: rule
title_zh: ID 格式
title_en: ID format
summary_zh: 世界事实/模板/角色/支线/节点/线索/锚点等 ID 需 1–16 字符，只能字母、数字、下划线、连字符；name/title ≤64，事实正文 ≤1024，线索正文 ≤512。
summary_en: Ids for world facts/templates/characters/arcs/nodes/clues/anchors are 1-16 chars of letters, digits, underscore or hyphen; name/title ≤64, fact text ≤1024, clue content ≤512.
related: constraints.unique_ids, constraints.world_split_files
error: id_too_long, invalid_id
audience: editor, author

## rules.runtime_fields_forbidden
category: rule
title_zh: 禁止静态写运行时字段
title_en: Runtime-only fields forbidden
summary_zh: scheduled_events、anchorsFired、actorGoals、pendingProposals、privateMessages、secretClaims、sideQuests、gates 等由运行时拥有；静态草稿写入会被 unknown_field 拒绝。
summary_en: scheduled_events, anchorsFired, actorGoals, pendingProposals, privateMessages, secretClaims, sideQuests, gates and similar are runtime-owned; writing them in static drafts fails unknown_field.
consequence_zh: 静态剧本只写种子和规则；运行时 AI 通过 deltas 提交提案，由引擎校验后写入
consequence_en: Static files hold seeds/rules only; runtime AI submits proposals via deltas which the engine validates and applies
related: fields.extensible.extra, concepts.static_runtime
error: unknown_field
audience: editor, author

## rules.currency_items
category: rule
title_zh: 货币与物品
title_en: Currency and items
summary_zh: 货币没有独立钱包：用普通可堆叠物品表示（统一物品名 + 整数 count），deltas.items 按名称增减；只有主角有动态物品栏。
summary_en: There is no separate wallet: currency is a normal stackable item (one consistent name + integer count), adjusted by deltas.items by name; only the protagonist has runtime inventory.
consequence_zh: 物价、货币用法写进地区文档/commonKnowledge 与剧本简介或 promptExtras；NPC 物品是静态资料，交易/交接由叙事与模型 deltas 表达
consequence_en: Put prices/currency usage in region docs/commonKnowledge and scenario pitch/promptExtras; NPC items are static; trades/handoffs use narration and model deltas
related: fields.character.item.name, fields.character.item.count, pipeline.items_inventory, rules.items_inventory
audience: editor, author

## rules.items_inventory
category: rule
title_zh: 物品栏规则
title_en: Inventory rules
summary_zh: 主角初始物品栏来自主角 secret.items 中 count>0 的条目（同名合并）；运行时只通过主角侧物品名/count/worldItem 调整；物品文档经 worldItem 关联 docs.items。
summary_en: Protagonist initial inventory comes from protagonist secret.items with count>0 (merged by name); runtime adjusts only the protagonist side by item name/count/worldItem; item docs link via worldItem to docs.items.
consequence_zh: 物品扣到 0 或以下会被移除；NPC 不能有隐藏物品栏谜题；worldItem 必须存在（否则校验报 unknown_world_item）
consequence_en: Stacks are removed at count≤0; avoid hidden NPC inventory puzzles; worldItem must exist (else unknown_world_item)
related: fields.character.secretData.items, fields.world.docs.items, fields.world.itemEffect.worldItem
error: unknown_world_item, character_item_missing_name, empty_doc_item_key
audience: editor, author

## rules.ending_rules
category: rule
title_zh: 结局规则
title_en: Ending rules
summary_zh: 结局规则由 flag/npc/threat 原语组成；每条规则至少一个原语；match=all 全部规则满足，any 任一满足；结局按数组顺序评估，首个匹配生效。
summary_en: Ending rules use flag/npc/threat primitives; each rule needs at least one primitive; match=all requires all rules, any requires one; endings evaluate in order with first match winning.
consequence_zh: flag 可带 equals 和 evidenceAll/evidenceAny；npc 用 in 列表；threat 用 completed；规则对象是强类型 EndingRuleDef，未知字段被拒
consequence_en: flag may add equals and evidenceAll/evidenceAny; npc uses in list; threat uses completed; rule objects are typed EndingRuleDef and reject unknown fields
related: fields.arc.ending.rules, pipeline.ending_resolution, rules.evidence_rules
error: ending_invalid_rule
audience: editor, author

## rules.evidence_rules
category: rule
title_zh: 证据规则
title_en: Evidence rules
summary_zh: evidenceAll 是关键词组数组（每组至少一个命中）；evidenceAny 是关键词数组（任一命中）；两者同时出现都要满足；没有 evidence 的 flag 规则默认信任 flag。
summary_en: evidenceAll is its array of keyword groups (at least one match per group); evidenceAny is a keyword array (any match); if both are present both must pass; without evidence the flag is trusted by default.
consequence_zh: 模型写入的结局 flag 若声明的证据未命中本回合证据文本，会被引擎过滤；advanceAnyKeywords 也会从叙事/事实/事件匹配（排除同分句否定）
consequence_en: Ending flags whose declared evidence does not match this turn's evidence text are filtered out; advanceAnyKeywords also matches narration/facts/events while skipping negated same-clause hits
related: fields.arc.endingRule.evidenceAll, fields.arc.endingRule.evidenceAny, fields.arc.node.advanceAnyKeywords, pipeline.apply_stage
audience: editor, author

## rules.narrative_guard
category: rule
title_zh: 叙事文本守卫
title_en: Narrative text guard
summary_zh: 叙事层与文本清理会对未锁定事实/秘密/真名做归一化关键词检查，命中后硬拦截并重试/重写，防止提前泄漏。
summary_en: Narrative and sanitization check normalized keywords for locked facts, secrets and true names, hard-rejecting and retrying/rewriting to prevent early leaks.
consequence_zh: 作者提供 keywords 能决定拦截是否精准；泛词导致误拦截，缺失 keywords 的锁定事实用全文匹配（很难命中但容易漏写内容）
consequence_en: Author keywords determine guard precision; generic words cause false blocks, while a locked fact without keywords matches its whole text (easy to bypass/forget)
related: pipeline.locked_facts, fields.world.fact.keywords, secrets.keywords
audience: editor, author

## rules.prompt_extras
category: rule
title_zh: promptExtras 扩展提示词
title_en: promptExtras extension prompts
summary_zh: scenario.promptExtras 只能包含 facts/character_agent/narrative/state/review/summarize 六个字段，值为草稿内已有文本文件相对路径（≤1MB）。
summary_en: scenario.promptExtras allows only facts/character_agent/narrative/state/review/summarize fields; values are relative paths to existing draft text files (≤1MB).
consequence_zh: 运行时追加在对应阶段提示词末尾的 <scenario_extras priority="lower"> 中，不能覆盖核心规则；未知阶段键会报 unknown_field
consequence_en: Appended at runtime inside <scenario_extras priority="lower"> after the stage prompt; cannot override core rules; unknown stage keys report unknown_field
related: fields.scenario.promptExtras, constraints.prompt_extras_structure
error: unknown_field, missing_file, path_escape, file_too_large
audience: editor, author

## rules.language
category: rule
title_zh: 语言规则
title_en: Language rule
summary_zh: scenario.language 只能是 zh-CN 或 en，决定运行时提示词与部分引擎文案语言；创作目标语言由编辑器草稿语言决定。
summary_en: scenario.language must be zh-CN or en and selects runtime prompt language; authoring target language is decided by editor draft language.
related: fields.scenario.language
error: invalid_language
audience: editor, author
