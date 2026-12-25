# constraints

## constraints.unique_ids
category: constraint
title_zh: ID 唯一性
title_en: ID uniqueness
summary_zh: 地区/派系/角色共享 Actor ID 空间；角色、支线、节点、线索、秘密 ID 全草稿唯一；重复 ID 会指向不确定对象。
summary_en: Regions/factions/characters share the Actor ID space; character, arc, node, clue and secret ids must be unique across the draft; duplicates make references ambiguous.
related: rules.id_format
error: duplicate_region, duplicate_faction, duplicate_character, duplicate_arc, duplicate_node, duplicate_clue, duplicate_secret, duplicate_world_fact, duplicate_anchor, duplicate_ending, id_too_long, invalid_id
audience: editor, author

## constraints.world_split_files
category: constraint
title_zh: 地区/派系拆分文件
title_en: Split region/faction files
summary_zh: world/world.json 不允许内联 regions/factions 数组；每个地区写 world/regions/<id>.json，每个派系写 world/factions/<id>.json，一实体一文件且无外层包装。
summary_en: world/world.json must not contain inline regions/factions arrays; write each region to world/regions/<id>.json and each faction to world/factions/<id>.json, one entity per file with no wrapper.
consequence_zh: 文件名建议等于实体 id；JSON 中出现内联数组即报 inline_regions_unsupported / inline_factions_unsupported
consequence_en: Prefer file name equal to entity id; inline arrays report inline_regions_unsupported / inline_factions_unsupported
related: fields.world.region.id, fields.world.faction.id, concepts.package
error: inline_regions_unsupported, inline_factions_unsupported, region_missing_id, faction_missing_id
audience: editor, author

## constraints.region_hierarchy
category: constraint
title_zh: 地区层级
title_en: Region hierarchy
summary_zh: parentId 可构造多层地区（如国→市→区）；父级必须存在、不能指向自己或成环；地点文本匹配取最深/最长地区并把上级 lore 纳入上下文。
summary_en: parentId builds multi-level regions (country → city → district); parent must exist and cannot self-reference or cycle; location matching picks deepest/longest and includes ancestor lore.
related: fields.world.region.parentId, fields.scenario.entry.location, pipeline.node_advance
error: region_unknown_parent, region_parent_self, region_parent_cycle, unknown_entry_location
audience: editor, author

## constraints.common_knowledge
category: constraint
title_zh: commonKnowledge 要求
title_en: commonKnowledge requirement
summary_zh: 每个地区和派系必须有非空 commonKnowledge（建议 3–5 条具体常识：习俗、物价、规矩、传闻、地理、危险）。
summary_en: Every region and faction must have non-empty commonKnowledge (3-5 concrete facts: customs, prices, rules, rumors, geography, dangers).
consequence_zh: 为空会触发 region/faction_common_knowledge_missing 警告并让上下文贫乏；常识会公开给玩家与角色
consequence_en: Empty triggers region/faction_common_knowledge_missing warnings and thin context; common knowledge is visible to players/characters
related: fields.world.region.commonKnowledge, fields.world.faction.commonKnowledge
error: region_common_knowledge_missing, faction_common_knowledge_missing
audience: editor, author

## constraints.world_docs
category: constraint
title_zh: 世界文档索引
title_en: World docs index
summary_zh: world.docs.world 指向总览文档；docs.regions/factions/items 的 key 必须匹配已有地区/派系/物品 key，路径必须存在且不逃出草稿根目录。
summary_en: world.docs.world points to overview; docs.regions/factions/items keys must match existing region/faction/item keys; paths must exist inside draft root.
consequence_zh: 进入地区时对应地区文档注入上下文；物品文档通过主角物品栏 worldItem 显示；缺失路径/越界/超长均阻断校验
consequence_en: Region docs enter context in that region; item docs render for protagonist worldItem; missing/escaping/oversized files block validation
related: fields.world.docs.world, fields.world.docs.regions, fields.world.docs.items
error: world_doc_missing, unknown_doc_region, unknown_doc_faction, empty_doc_item_key, missing_file, path_escape, file_too_large
audience: editor, author

## constraints.world_fact_locking
category: constraint
title_zh: 世界事实剧情锁
title_en: World fact gating
summary_zh: facts[].lockedUntil 必须是已有 node id；建议同时写 2–5 个 distinctive keywords；到达该节点后解锁。
summary_en: facts[].lockedUntil must be an existing node id and should pair with 2-5 distinctive keywords; it unlocks at that node.
consequence_zh: 未写 keywords 的锁定事实给 world_fact_locked_without_keywords 警告；关键词过宽会误拦截正常叙事，过窄会漏防并浪费重试
consequence_en: A locked fact without keywords warns world_fact_locked_without_keywords; overly broad keywords cause false blocks, narrow ones leak or cost retries
related: fields.world.fact.lockedUntil, fields.world.fact.keywords, pipeline.locked_facts, rules.narrative_guard
error: unknown_locked_until, world_fact_locked_without_keywords
audience: editor, author

## constraints.character_readiness
category: constraint
title_zh: AI-ready 角色卡
title_en: AI-ready character card
summary_zh: 每个角色（含 PLAYER 主角）都应按完整角色卡创作：persona、examples、1–3 条非空 secrets、2+ beliefs、motives、constraints、items、agenda（2–5 步，hoursPerStep>0）与关系种子；空字段会警告或导致扮演扁平。
summary_en: Every character (including PLAYER protagonist) should be authored as a full AI-ready card: persona, examples, 1-3 non-empty secrets, 2+ beliefs, motives, constraints, items, agenda (2-5 steps with hoursPerStep>0) and relation seeds; empty fields warn or produce flat roleplay.
consequence_zh: 主角 agenda 在 PLAYER 时休眠，被自定义主角替换保留为 AI 后生效；不要把主角写成只给玩家文字描述
consequence_en: The protagonist agenda is dormant while PLAYER and activates if kept as AI after replacement; do not author the protagonist as player-only prose
related: fields.character.secretData.persona, fields.character.secretData.secrets, fields.character.agenda.steps, concepts.character_model
error: character_secrets_missing, character_persona_missing, character_examples_missing, character_beliefs_missing, character_agenda_missing, invalid_agenda_hours
audience: editor, author

## constraints.character_ids
category: constraint
title_zh: 角色 ID 与控制
title_en: Character id and control
summary_zh: 角色 public.id 必须等于 secret.id 且目录名一致；actor ID 唯一；只有 scenario.playerId 角色 control=PLAYER，其他都是 AI；party 只能引用已有 AI 角色。
summary_en: Character public.id must equal secret.id and directory name; actor ids are unique; only scenario.playerId has control=PLAYER and others are AI; party references existing AI characters only.
related: fields.character.public.id, fields.character.public.control, fields.scenario.playerId, fields.scenario.party
error: character_missing_id, character_id_mismatch, duplicate_character, character_missing_name, character_missing_control, character_invalid_control, player_control_invalid, missing_player_card, unknown_party_member
audience: editor, author

## constraints.secret_definition
category: constraint
title_zh: 秘密定义
title_en: Secret definition
summary_zh: 每个秘密有全稿唯一 id、非空 text、2–5 个区分度关键词、knownBy 至少含拥有者且引用已有角色；不要用泛词。
summary_en: Each secret has a draft-unique id, non-empty text, 2-5 distinctive keywords, and knownBy including the owner with existing character ids; avoid generic words.
related: fields.character.secretEntry.id, fields.character.secretEntry.keywords, fields.character.secretEntry.knownBy, secrets.keywords
error: secret_missing_id, secret_missing_text, duplicate_secret, unknown_secret_known_by
audience: editor, author

## constraints.relation_seeds
category: constraint
title_zh: 关系种子文件
title_en: Relation seed file
summary_zh: relations.jsonl 每行一个合法 JSON，字段固定为 source/observer/subject/topic/knownAs/knowsIdentity/knownSecretIds/attitude/text/how；未知字段报 unknown_relation_field。
summary_en: relations.jsonl has one valid JSON object per line with fixed fields source/observer/subject/topic/knownAs/knowsIdentity/knownSecretIds/attitude/text/how; unknown fields report unknown_relation_field.
consequence_zh: 运行时日志字段（如 to、secretId、confidence、importance、keyEvent、sourceEventId）不属于静态种子模型，不要写进 relations.jsonl；subject 必须已有角色，observer 建议本角色 id
consequence_en: Runtime log fields (to, secretId, confidence, importance, keyEvent, sourceEventId) are not part of static seed schema and must not appear in relations.jsonl; subject must exist, observer should be the owning character id
related: fields.character.relation.subject, fields.character.relation.topic
error: unknown_relation_field, invalid_relation_json, unknown_relation_target, read_failed
audience: editor, author

## constraints.agenda_structure
category: constraint
title_zh: agenda 结构
title_en: Agenda structure
summary_zh: agenda 建议 2–5 个具体步骤；hoursPerStep 若填写必须 >0（省略时默认 2 小时/步）；步骤可为字符串或 {summary, detail} 对象。
summary_en: agenda should have 2-5 concrete steps; hoursPerStep must be >0 when set (defaults to 2 hours/step when omitted); steps may be strings or {summary, detail} objects.
related: fields.character.agenda.steps, fields.character.agenda.hoursPerStep, pipeline.agenda_offscreen
error: invalid_agenda_hours, character_agenda_missing
audience: editor, author

## constraints.arc_structure
category: constraint
title_zh: 支线结构
title_en: Arc structure
summary_zh: 每个 arc 有唯一 id、标题、至少 1 个节点（ord 为正且唯一，scene/options 非空）、结局、线索与威胁；startArc 必须存在。
summary_en: Each arc has a unique id, title, at least 1 node (positive unique ord, non-empty scene/options), endings, clues and threats; startArc must exist.
related: fields.arc.id, fields.arc.nodes, fields.arc.node.ord, fields.arc.option.kind, pipeline.node_advance
error: arc_missing_id, duplicate_arc, arc_missing_title, arc_no_nodes, node_missing_id, duplicate_node, node_invalid_ord, node_duplicate_ord, node_missing_scene, node_no_options, option_missing_text, option_invalid_kind, start_arc_missing
audience: editor, author

## constraints.arc_notes
category: constraint
title_zh: cause.md / truth.md
title_en: cause.md / truth.md
summary_zh: 推荐每个 arc 写 cause.md（起因）与 truth.md（GM 真相）；文件存在时运行时优先于 arc.json 的 cause/truth 字段。
summary_en: Each arc should include cause.md (why it happens) and truth.md (GM-only truth); when present runtime prefers them over arc.json cause/truth fields.
related: fields.arc.cause, fields.arc.truth, concepts.public_secret
audience: editor, author

## constraints.anchors_structure
category: constraint
title_zh: anchors 结构
title_en: Anchor structure
summary_zh: anchor 需要唯一 id、合法 day/hour/minute、非空 event；effects 的 flags/affinity 可写多个 key；intents 每项写 owner/goal/steps；items 写 name/count/worldItem。
summary_en: An anchor needs unique id, valid day/hour/minute and non-empty event; effects flags/affinity accept multiple keys; each intent has owner/goal/steps; items use name/count/worldItem.
related: fields.world.anchor.effects, fields.world.anchorEffects.flags, fields.world.intent.owner, fields.world.itemEffect.name, pipeline.anchors
error: anchor_missing_id, duplicate_anchor, anchor_invalid_day, anchor_invalid_hour, anchor_invalid_minute, anchor_missing_event, anchor_event_too_long
audience: editor, author

## constraints.reaction_structure
category: constraint
title_zh: reactions 结构
title_en: Reaction structure
summary_zh: reaction 条件 when 为 flag/equals 与 eventContains/eventContainsAny 组合；effects 支持 flags/facts/affinity/intents/items/notice；once 默认 true。
summary_en: Reaction when combines flag/equals with eventContains/eventContainsAny; effects support flags/facts/affinity/intents/items/notice; once defaults to true.
related: fields.world.reaction.when, fields.world.reaction.effects, fields.world.reaction.once, pipeline.reactions
audience: editor, author

## constraints.template_usage
category: constraint
title_zh: 模板使用
title_en: Template usage
summary_zh: 模板 id 唯一且 ≤16；只有 data.transientBase=true 的模板会被 new_actors 选作临时角色基类；default=true 提供兜底；tags 参与 name/role 匹配。
summary_en: Template ids are unique and ≤16 chars; only data.transientBase=true templates are eligible as new_actors bases; default=true provides fallback; tags score name/role matching.
related: fields.template.id, fields.template.data.transientBase, fields.template.data.default, fields.template.data.tags
error: template_missing_id, template_missing_name, template_name_too_long, parse_error
audience: editor, author

## constraints.ending_structure
category: constraint
title_zh: 结局结构
title_en: Ending structure
summary_zh: 每条结局需要 id/text 与非空 rules；规则必须有 flag/npc/threat 之一；证据字段必须为数组（evidenceAll 为数组的数组，evidenceAny 为字符串数组）；in 为状态数组。
summary_en: Each ending needs id/text and non-empty rules; each rule needs flag/npc/threat; evidence fields must be arrays (evidenceAll array of arrays, evidenceAny string array); in is a status array.
related: fields.arc.ending.rules, fields.arc.endingRule.flag, rules.ending_rules, rules.evidence_rules
error: ending_missing_id, duplicate_ending, ending_missing_text, ending_invalid_rule
audience: editor, author

## constraints.threat_structure
category: constraint
title_zh: 威胁结构
title_en: Threat structure
summary_zh: 每个威胁必须有 name 与非空 steps；hoursPerStep>0；places 为空或与 steps 等长；failOutcome 必须是同 arc endings 中的 id。
summary_en: Each threat needs name and non-empty steps; hoursPerStep>0; places empty or same length as steps; failOutcome must exist in the same arc endings.
related: fields.arc.threat.name, fields.arc.threat.steps, fields.arc.threat.failOutcome, pipeline.threat_progression
error: threat_missing_name, threat_missing_steps, threat_invalid_hours, threat_places_mismatch, threat_unknown_outcome
audience: editor, author

## constraints.prompt_extras_structure
category: constraint
title_zh: promptExtras 结构
title_en: promptExtras structure
summary_zh: promptExtras 只允许 facts、character_agent、narrative、state、review、summarize 六个键；每个非空值必须是草稿内已有文本文件的相对路径。
summary_en: promptExtras allows only facts, character_agent, narrative, state, review and summarize; each non-empty value must be a relative path to an existing draft text file.
related: fields.scenario.promptExtras.facts, rules.prompt_extras
error: unknown_field, missing_file, path_escape, file_too_large
audience: editor, author

## constraints.character_items
category: constraint
title_zh: 角色物品
title_en: Character items
summary_zh: 每个 item 必须有非空 name；worldItem 若填写必须匹配 world.docs.items key；主角 items 的 count 是新开局/重置初始库存，count<=0 忽略；其他角色物品为静态资料。
summary_en: Each item needs non-empty name; worldItem must match a world.docs.items key; protagonist items counts seed initial inventory on new game/reset and count<=0 are skipped; others are static.
related: fields.character.item.name, fields.character.item.worldItem, fields.character.item.count, pipeline.items_inventory
error: character_item_missing_name, unknown_world_item
audience: editor, author

## constraints.membership_knowledge
category: constraint
title_zh: 成员与组织知识
title_en: Membership and org knowledge
summary_zh: memberships.actorId/orgId、orgKnowledge.orgId/factId 必须引用已有对象；clearance ≥ minClearance 时对应 world fact 文本进入角色组织知识；confidence 建议 0..1。
summary_en: memberships actorId/orgId and orgKnowledge orgId/factId must reference existing objects; when clearance ≥ minClearance the world fact text enters the character's org knowledge; confidence should be 0..1.
related: fields.world.memberships, fields.world.orgKnowledge, pipeline.membership_knowledge
error: unknown_member, unknown_membership_faction, unknown_org_reference, unknown_fact_reference
audience: editor, author

## constraints.extra_extension
category: constraint
title_zh: extra 扩展位约定
title_en: extra slot convention
summary_zh: 作者自定义字段只能放进固定 extra 对象；extra 之外未定义字段报 unknown_field 且不进入运行时/序列化；extra 内容引擎不解释，不应依赖它实现机制。
summary_en: Author-defined fields belong only in the fixed extra object; undefined fields outside extra report unknown_field and never enter runtime/serialization; engine ignores extra contents so never rely on it for mechanics.
related: fields.extensible.extra, concepts.author_extra, rules.unknown_fields
error: unknown_field
audience: editor, author
