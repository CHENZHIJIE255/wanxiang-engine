## constraints.unique_ids
category: constraint
title: ID 唯一性
summary: 地区/派系/角色共享 Actor ID 空间；角色、支线、节点、线索、秘密 ID 全草稿唯一；重复定义会触发 duplicate_* 校验错误并让引用指向不确定对象。
consequence: 重复 ID 以及过长/非法字符会阻断校验（duplicate_*、id_too_long、invalid_id）；格式见 rules.id_format。
related: rules.id_format, fields.world.region.id, fields.world.faction.id, fields.character.public.id, fields.arc.id, fields.character.secretEntry.id
audience: editor, author

## constraints.world_split_files
category: constraint
title: 地区/派系拆分文件
summary: world/world.json 不允许内联 regions/factions 数组；每个地区写 world/regions/{id}.json，每个派系写 world/factions/{id}.json，一实体一文件且无外层包装。
consequence: 文件名建议等于实体 id；JSON 中出现内联数组即报 inline_regions_unsupported / inline_factions_unsupported
related: fields.world.region.id, fields.world.faction.id, concepts.package, rules.id_format
audience: editor, author

## constraints.region_hierarchy
category: constraint
title: 地区层级
summary: parentId 可构造多层地区（如国→市→区）；父级必须存在、不能指向自己或成环；地点文本匹配取最深/最长地区并把上级 lore 纳入上下文。
body: 示例：r_germany ← r_berlin（parentId=r_germany）← r_mitte（parentId=r_berlin）；当前地点 r_mitte 时上下文包含三级地区 lore。
consequence: 父级不存在、自引用或成环会阻断校验（region_unknown_parent、region_parent_self、region_parent_cycle）；地点名称重叠会导致匹配偏差。
related: fields.world.region.parentId, fields.scenario.entry.location, pipeline.node_advance, constraints.common_knowledge
audience: editor, author

## constraints.common_knowledge
category: constraint
title: commonKnowledge 要求
summary: 每个地区和派系都应有非空 commonKnowledge（建议 3–5 条具体常识：习俗、物价、规矩、传闻、地理、危险）；这是质量与上下文要求，非阻断错误。
consequence: 为空只触发 region/faction_common_knowledge_missing 警告（不阻断校验）；常识会公开给玩家与角色，用于地区/派系上下文和图鉴。
related: fields.world.region.commonKnowledge, fields.world.faction.commonKnowledge
audience: editor, author

## constraints.world_docs
category: constraint
title: 世界文档索引
summary: world.docs.world 指向总览文档；docs.regions/docs.factions 的 key 必须是已有地区/派系 ID；docs.items 自行定义物品 key（角色 item.worldItem 引用它们）；所有路径必须存在且不逃出草稿根目录。
body: docs 示例：{"world":"world/overview.md","regions":{"r_x":"world/regions/r_x.md"},"factions":{"f_x":"world/factions/f_x.md"},"items":{"key_x":"world/items/key_x.md"}}
consequence: docs.world 缺失只给 world_doc_missing 警告；未知地区/派系 key 或空 items key 报校验错误；路径缺失/越界/超长阻断校验；进入地区时地区文档注入上下文，物品文档随主角物品栏 worldItem 显示。
related: fields.world.docs.world, fields.world.docs.regions, fields.world.docs.factions, fields.world.docs.items, fields.character.item.worldItem, rules.items_inventory
audience: editor, author

## constraints.world_fact_locking
category: constraint
title: 世界事实剧情锁
summary: facts[].lockedUntil 必须是已有 node id；建议同时写 2–5 个 distinctive keywords；到达该节点后解锁。
consequence: 未写 keywords 的锁定事实给 world_fact_locked_without_keywords 警告；关键词过宽会误拦截正常叙事，过窄会漏防并浪费重试
related: fields.world.fact.lockedUntil, fields.world.fact.keywords, pipeline.locked_facts, rules.narrative_guard
audience: editor, author

## constraints.character_readiness
category: constraint
title: AI-ready 角色卡
summary: 每个角色（含 PLAYER 主角）都应按完整角色卡创作：persona、examples、1–3 条非空 secrets、2+ beliefs、motives、constraints、items、agenda（2–5 步，hoursPerStep>0）与关系种子；空字段会警告或导致扮演扁平。
consequence: 主角 agenda 在 PLAYER 时休眠，被自定义主角替换保留为 AI 后生效；不要把主角写成只给玩家文字描述
related: fields.character.secretData.persona, fields.character.secretData.secrets, fields.character.agenda.steps, concepts.character_model
audience: editor, author

## constraints.character_ids
category: constraint
title: 角色 ID 与控制
summary: 角色 public.id 必须等于 secret.id 且与目录名一致；actor ID 唯一；只有 scenario.playerId 角色 control=PLAYER，其他人物应为 AI；party 中的 id 必须存在（校验不强制其为 AI，但设计上只应放 AI 角色）。
consequence: ID 缺失/不一致/重复、control 缺失或非法阻断校验；party 引用不存在角色报 unknown_party_member；playerId 必须指向 control=PLAYER 的已有角色。
related: fields.character.public.id, fields.character.public.control, fields.scenario.playerId, fields.scenario.party
audience: editor, author

## constraints.secret_definition
category: constraint
title: 秘密定义
summary: 每个秘密有全稿唯一 id、非空 text、2–5 个区分度关键词、knownBy 至少含拥有者且引用已有角色；不要用泛词。
consequence: 缺失 id/text、重复 id、未知 knownBy 阻断校验；关键词过泛会造成暴露误报，过窄会漏检。
related: fields.character.secretEntry.id, fields.character.secretEntry.text, fields.character.secretEntry.keywords, fields.character.secretEntry.knownBy, secrets.keywords
audience: editor, author

## constraints.relation_seeds
category: constraint
title: 关系种子文件
summary: relations.jsonl 每行一个合法 JSON，字段固定为 source/observer/subject/topic/knownAs/knowsIdentity/knownSecretIds/attitude/text/how；未知字段报 unknown_relation_field。
consequence: 运行时日志字段（如 to、secretId、confidence、importance、keyEvent、sourceEventId）不属于静态种子模型，不要写进 relations.jsonl；subject 必须已有角色，observer 建议本角色 id
related: fields.character.relation.subject, fields.character.relation.topic
audience: editor, author

## constraints.agenda_structure
category: constraint
title: agenda 结构
summary: agenda 建议 2–5 个具体步骤；hoursPerStep 若填写必须 >0（省略时默认 2 小时/步）；步骤可为字符串或 {summary, detail} 对象。
consequence: hoursPerStep<=0 报 invalid_agenda_hours；agenda 缺失给 character_agenda_missing 警告（不阻断）；AI 角色不在场时按时间自动推进，PLAYER 角色 agenda 休眠。
related: fields.character.agenda.steps, fields.character.agenda.hoursPerStep, pipeline.agenda_offscreen
audience: editor, author

## constraints.arc_structure
category: constraint
title: 支线结构
summary: 每个 arc 有唯一 id、标题、至少 1 个节点（ord 为正且唯一，scene/options 非空）、结局、线索与威胁；startArc 必须存在。
consequence: 缺少节点、非正/重复 ord、缺少 scene/options 等阻断校验；startArc 不存在报 start_arc_missing；节点没有推进条件只给 node_advance_missing 警告。
related: fields.arc.id, fields.arc.nodes, fields.arc.node.ord, fields.arc.option.kind, pipeline.node_advance
audience: editor, author

## constraints.arc_notes
category: constraint
title: cause.md / truth.md
summary: 推荐每个 arc 写 cause.md（起因）与 truth.md（GM 真相）；文件存在时运行时优先于 arc.json 的 cause/truth 字段。
consequence: 文档本身不参与校验；文件存在时运行时优先读取 cause.md/truth.md，忽略 arc.json 里对应字段。
related: fields.arc.cause, fields.arc.truth, concepts.public_secret
audience: editor, author

## constraints.anchors_structure
category: constraint
title: anchors 结构
summary: anchor 需要唯一 id、合法 day/hour/minute、非空 event；effects 的 flags/affinity 可写多个 key；intents 每项写 owner/goal/steps；items 写 name/count/worldItem。
consequence: 缺失 id/event、非法时间、重复 id 阻断校验；effects 在锚点到点时自动应用，visible/witnessedBy 决定玩家可见与目击记录。
related: fields.world.anchor.effects, fields.world.anchorEffects.flags, fields.world.intent.owner, fields.world.itemEffect.name, pipeline.anchors
audience: editor, author

## constraints.reaction_structure
category: constraint
title: reactions 结构
summary: reaction 条件 when 为 flag/equals 与 eventContains/eventContainsAny 组合；effects 支持 flags/facts/affinity/intents/items/notice；once 默认 true。
consequence: when/effects 内未知字段报 unknown_field；default once=true 只触发一次；匹配只看本回合 newEvents 摘要与当前 flags，不扫描整段叙事。
related: fields.world.reaction.when, fields.world.reaction.effects, fields.world.reaction.once, pipeline.reactions
audience: editor, author

## constraints.template_usage
category: constraint
title: 模板使用
summary: 模板 id 唯一且 ≤16；只有 data.transientBase=true 的模板会被 new_actors 选作临时角色基类；default=true 提供兜底；tags 参与 name/role 匹配。
consequence: 模板 id 缺失/重复/非法阻断校验或导致解析失败；data.transientBase 不为 true 的模板不会被 new_actors 选中，default/tags 影响自动选择。
related: fields.template.id, fields.template.data.transientBase, fields.template.data.default, fields.template.data.tags
audience: editor, author

## constraints.ending_structure
category: constraint
title: 结局结构
summary: 每条结局需要 id/text 与非空 rules；规则必须有 flag/npc/threat 之一；证据字段必须为数组（evidenceAll 为数组的数组，evidenceAny 为字符串数组）；in 为状态数组。
body: 规则示例：[{"flag":"brief_delivered","evidenceAll":[["简报","盒子"],["交出","递出"]]},{"npc":"守卫","in":["captured","dead"]}]
consequence: rules 为空、缺少原语、id/text 缺失或重复阻断校验；没有 endings 只给 arc_endings_missing 警告；证据/状态字段形状错误会导致解析失败。
related: fields.arc.ending.rules, fields.arc.endingRule.flag, rules.ending_rules, rules.evidence_rules
audience: editor, author

## constraints.threat_structure
category: constraint
title: 威胁结构
summary: 每个威胁必须有 name 与非空 steps；hoursPerStep>0；places 为空或与 steps 等长；failOutcome 必须是同 arc endings 中的 id。
consequence: 字段违规（name/steps/hoursPerStep/places/failOutcome）阻断校验；没有 threats 只给 arc_threats_missing 警告；威胁按时间推进并在完成时触发 failOutcome。
related: fields.arc.threat.name, fields.arc.threat.steps, fields.arc.threat.failOutcome, pipeline.threat_progression
audience: editor, author

## constraints.prompt_extras_structure
category: constraint
title: promptExtras 结构
summary: promptExtras 只允许 facts、character_agent、narrative、state、review、summarize 六个键；每个非空值必须是草稿内已有文本文件的相对路径。
consequence: 未知阶段键报 unknown_field；文件缺失/越界/超限阻断校验；每个阶段只读取对应扩展文件并以较低优先级追加。
related: fields.scenario.promptExtras.facts, rules.prompt_extras
audience: editor, author

## constraints.character_items
category: constraint
title: 角色物品
summary: 每个 item 必须有非空 name；worldItem 若填写必须匹配 world.docs.items key；主角 items 的 count 是新开局/重置初始库存，count<=0 忽略；其他角色物品为静态资料。
consequence: 空 name 或未知 worldItem 阻断校验；主角 items 中 count<=0 的条目不进入初始物品栏；其他角色 items 是静态资料，不进入运行时物品栏。
related: fields.character.item.name, fields.character.item.worldItem, fields.character.item.count, pipeline.items_inventory
audience: editor, author

## constraints.membership_knowledge
category: constraint
title: 成员与组织知识
summary: memberships.actorId/orgId、orgKnowledge.orgId/factId 必须引用已有对象；clearance ≥ minClearance 时对应 world fact 文本进入角色组织知识；confidence 建议 0..1。
consequence: 空或未知引用阻断校验（unknown_member / unknown_membership_faction / unknown_org_reference / unknown_fact_reference）；clearance 不达标的组织知识不会出现在角色视图。
related: fields.world.memberships, fields.world.orgKnowledge, pipeline.membership_knowledge
audience: editor, author

## constraints.extra_extension
category: constraint
title: extra 扩展位约定
summary: 作者自定义字段只能放进固定 extra 对象；extra 之外未定义字段报 unknown_field 且不进入运行时/序列化；extra 内容引擎不解释，不应依赖它实现机制。
consequence: extra 之外的未知字段报 unknown_field 且不会进入序列化/运行时；extra 内容原样保留但不参与校验机制或提示词解释。
related: fields.extensible.extra, concepts.author_extra, rules.unknown_fields
audience: editor, author
