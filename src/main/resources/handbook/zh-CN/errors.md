## anchor_event_too_long
summary: anchor.event 超过 200 字符。缩短事件描述，细节写进 effects/notice。

## anchor_invalid_day
summary: anchor.day 必须 ≥1。改成合法世界日。

## anchor_invalid_hour
summary: anchor.hour 必须在 0–23。改成合法小时。

## anchor_invalid_minute
summary: anchor.minute 必须在 0–59。改成合法分钟。

## anchor_missing_event
summary: 时间锚点缺少非空 event。补上到点时会记录/注入的事件文本。

## anchor_missing_id
summary: 时间锚点缺少 id。为每个 anchor 写唯一 id（如 an_1）。

## arc_endings_missing
summary: arc 没有 endings；建议至少写 1 个结局，否则主线无法结束。

## arc_missing_id
summary: arc.json 缺少 id。补上唯一支线 id（如 a_main）。

## arc_missing_title
summary: arc 缺少标题。补上非空 title。

## arc_no_nodes
summary: arc 没有任何节点。至少写 1 个节点并填写 ord/scene/options。

## arc_threats_missing
summary: arc 没有 threats 时间压力；建议至少 1 个威胁。

## clue_content_too_long
summary: 线索正文超过 512 字符。压缩成玩家可读的一条线索。

## clue_missing_content
summary: 线索缺少内容。补上玩家可见的 content。

## clue_missing_id
summary: 线索缺少 id。补上唯一线索 id（如 cl_1）。

## clue_node_unreachable_hint
summary: 线索绑定的节点没有任何推进条件，可能导致线索实际不可达；给该节点加推进条件。

## clue_unknown_node
summary: 线索引用了不存在的节点（必须在同一 arc 内）。改成已有 node id。

## duplicate_anchor
summary: 锚点 id 重复。给每个 anchor 唯一 id。

## duplicate_arc
summary: 支线 id 重复。给每个 arc 唯一 id。

## duplicate_character
summary: 角色 id 重复。每个角色目录使用唯一 id 且匹配 public/secret。

## duplicate_clue
summary: 线索 id 重复（全稿唯一）。改唯一 id。

## duplicate_ending
summary: 同一 arc 内结局 id 重复。改唯一结局 id。

## duplicate_faction
summary: 派系 id 重复。每个派系文件使用唯一 id。

## duplicate_node
summary: 节点 id 重复（全稿唯一）。改唯一节点 id。

## duplicate_region
summary: 地区 id 重复。每个地区文件使用唯一 id。

## duplicate_secret
summary: 秘密 id 重复（全稿唯一）。改唯一秘密 id。

## duplicate_world_fact
summary: 世界事实 id 重复。给每条 fact 唯一 id。

## empty_doc_item_key
summary: docs.items 中有空 key。删除空 key 或写有效物品 key。

## ending_invalid_rule
summary: 结局规则缺少可识别原语；每条规则必须包含 flag、npc、threat 之一。

## ending_missing_id
summary: 结局缺少 id。补上本 arc 内唯一结局 id。

## ending_missing_text
summary: 结局缺少 text。补上玩家可见的结局文本。

## node_advance_missing
summary: 节点没有推进条件；给节点加 advanceAnyFlags/advanceOnLocation/advanceAnyKeywords 之一，避免依赖模型猜测。

## node_duplicate_ord
summary: 同一 arc 内节点 ord 重复。改成唯一顺序号。

## node_invalid_ord
summary: 节点 ord 必须为正整数。改成 ≥1 的顺序号。

## node_missing_id
summary: 节点缺少 id。补上唯一节点 id。

## node_missing_scene
summary: 节点缺少 scene。补上当前场景描述。

## node_no_options
summary: 节点没有 options；至少写 1 个行动选项（推荐 4 个）。

## option_invalid_kind
summary: 选项 kind 不是 talk/investigate/push/risk。改成允许的枚举值。

## option_missing_text
summary: 选项缺少 text。补上具体可执行的行动文本。

## threat_invalid_hours
summary: threat.hoursPerStep 必须 >0。改成正的小时数。

## threat_missing_name
summary: 威胁缺少 name。补上非空名称并与 npc/ending 引用一致。

## threat_missing_steps
summary: 威胁缺少 steps。补上非空步骤列表。

## threat_places_mismatch
summary: threat.places 非空时长度必须与 steps 相等。补齐/删除 places。

## threat_unknown_outcome
summary: threat.failOutcome 引用了不存在的结局 id。改成同 arc endings 中的 id。

## character_agenda_missing
summary: 角色没有 agenda；给角色写 2–5 步长期幕后目标，让 AI 角色/主角替换后不会静止。

## character_beliefs_missing
summary: 角色没有 beliefs；补 2+ 条角色信念作为认知边界和偏见。

## character_examples_missing
summary: 角色没有 examples；补示例台词/行为以稳定角色口吻。

## character_id_mismatch
summary: public.json 与 secret.json 的 id 不一致。两处改为同一角色 id。

## character_invalid_control
summary: 角色 control 不是 PLAYER 或 AI。改成合法值（只有主角 PLAYER）。

## character_item_missing_name
summary: 角色物品缺少 name。补上物品名称。

## character_missing_control
summary: 角色缺少 control。写明 PLAYER（仅主角）或 AI。

## character_missing_id
summary: public.json 缺少 id。补上唯一角色 id。

## character_missing_name
summary: 角色缺少 name。补上规范名。

## character_name_too_long
summary: 角色 name 超过 64 字符。缩短名称。

## character_persona_missing
summary: 角色缺少 persona；补人格、背景、口吻与约束，避免扮演扁平。

## character_secrets_missing
summary: 角色没有 secrets；包括主角在内建议 1–3 条具体秘密，驱动暴露与认知冲突。

## invalid_agenda_hours
summary: agenda.hoursPerStep 必须 >0。改成正数（或省略使用默认 2 小时/步）。

## invalid_belief_certainty
summary: belief.certainty 必须在 0–1。改成该范围内的数值。

## invalid_belief_layer
summary: belief.layer 不是 CORE_WORLDVIEW/CURRENT/COMMON。改成允许值。

## invalid_belief_truth
summary: belief.truthValue 不是 TRUE/FALSE/UNKNOWN。改成允许值。

## invalid_relation_json
summary: relations.jsonl 某行不是合法 JSON。每行写一个 JSON 对象，无尾随逗号。

## read_failed
summary: 读取角色 relations.jsonl 失败（IO/编码/大小）。检查文件存在、UTF-8 且 ≤1MB。

## secret_missing_id
summary: 秘密缺少 id。补上全稿唯一秘密 id。

## secret_missing_text
summary: 秘密缺少 text。补上具体剧情真相。

## unknown_relation_field
summary: relations.jsonl 出现固定字段外的 key。静态种子只允许 source/observer/subject/topic/knownAs/knowsIdentity/knownSecretIds/attitude/text/how。

## unknown_relation_target
summary: relations.jsonl 的 subject 指向不存在的角色。改成已有角色 id。

## unknown_secret_known_by
summary: secret.knownBy 指向不存在的角色 id。改成已有角色 id（至少含拥有者）。

## file_too_large
summary: 文件超过大小限制（JSON ≤2MB，文本 ≤1MB）。拆分或压缩内容。

## missing_file
summary: docs/promptExtras 指向的文件不存在或为目录。创建文件或修正相对路径。

## missing_manifest
summary: 缺少 scenario.json。草稿/剧本根目录必须有 scenario.json。

## missing_root
summary: 剧本根目录不存在。检查草稿/导入路径。

## parse_error
summary: JSON 解析失败：非法 JSON、字段类型不匹配或剧本包读取异常。修正 JSON/字段类型，不要使用注释、围栏或尾随逗号。

## path_escape
summary: 文档路径逃出草稿根目录（包含 .. 或绝对路径）。改成草稿内相对路径。

## template_missing_id
summary: 模板缺少 id。补上全稿唯一模板 id。

## template_missing_name
summary: 模板缺少 name。补上非空模板名。

## template_name_too_long
summary: 模板 name 超过 64 字符。缩短名称。

## invalid_enum
summary: 枚举字段值不在允许列表（如 kind/option.kind）。改成允许值。

## invalid_language
summary: scenario.language 只能是 zh-CN 或 en。改成合法语言码。

## missing_entry_location
summary: scenario.entry 缺少 location。补上已有地区 id。

## missing_name
summary: scenario.json 缺少 name。补上剧本名。

## missing_player_card
summary: scenario.playerId 指向的角色卡不存在。先创建对应角色目录或修正 playerId。

## missing_player_id
summary: scenario.json 缺少 playerId。补上主角角色 id。

## missing_start_arc
summary: scenario.json 缺少 startArc。补上起始支线 id。

## player_control_invalid
summary: playerId 指向的角色 control 不是 PLAYER。确认只有主角写 control=PLAYER。

## start_arc_missing
summary: startArc 在 arcs 中找不到对应支线。修正 id 或创建 arc.json。

## unsupported_schema_version
summary: schemaVersion 不是 1。把 scenario.json 的 schemaVersion 改为 1。

## unknown_entry_location
summary: scenario.entry.location 指向不存在的地区 id。改成 world/regions/*.json 中已有 id。

## unknown_party_member
summary: scenario.party 引用了不存在的角色 id。改成已有 AI 角色 id。

## faction_common_knowledge_missing
summary: 派系没有 commonKnowledge；补 3–5 条当地/内部常识。

## faction_missing_id
summary: 派系文件缺少 id。补上唯一派系 id。

## faction_missing_name
summary: 派系缺少 name。补上派系名称。

## faction_name_too_long
summary: 派系 name 超过 64 字符。缩短名称。

## inline_factions_unsupported
summary: world.json 出现了内联 factions 数组。删除它，每个派系写 world/factions/{id}.json。

## inline_regions_unsupported
summary: world.json 出现了内联 regions 数组。删除它，每个地区写 world/regions/{id}.json。

## region_common_knowledge_missing
summary: 地区没有 commonKnowledge；补 3–5 条本地常识。

## region_currency_too_long
summary: region.currency 超过 30 字符。缩短货币名。

## region_missing_id
summary: 地区文件缺少 id。补上唯一地区 id。

## region_missing_name
summary: 地区缺少 name。补上地区显示名。

## region_name_too_long
summary: 地区 name 超过 64 字符。缩短名称。

## region_parent_cycle
summary: 地区 parentId 形成循环。重新指向已有上级地区并打破环。

## region_parent_self
summary: 地区 parentId 指向自己。改成上级地区 id 或留空。

## region_unknown_parent
summary: 地区 parentId 指向不存在的地区。改成已有地区 id。

## unknown_character_region
summary: 角色 regionId 指向不存在的地区。改成已有地区 id 或留空。

## unknown_doc_faction
summary: docs.factions 的 key 不是已有派系 id。修正 key 或定义派系。

## unknown_doc_region
summary: docs.regions 的 key 不是已有地区 id。修正 key 或定义地区。

## unknown_fact_reference
summary: orgKnowledge.factId 指向不存在的 world fact。修正 factId。

## unknown_field
summary: 对象中出现引擎未定义的字段。删除/改名该字段；作者自定义资料应放进固定 extra 对象。

## unknown_locked_until
summary: fact.lockedUntil 引用了不存在的 node id。改成任一 arc 中已有节点 id。

## unknown_member
summary: memberships.actorId 指向不存在的角色。修正 actorId。

## unknown_membership_faction
summary: memberships.orgId 指向不存在的派系。修正 orgId。

## unknown_org_reference
summary: orgKnowledge.orgId 指向不存在的派系。修正 orgId。

## unknown_template_reference
summary: 角色 templates 引用了不存在的模板 id。修正 id 或创建模板。

## unknown_world_item
summary: 物品 worldItem 未在 world.docs.items 中定义。修正 key 或补物品文档映射。

## world_doc_missing
summary: world.docs.world 未配置世界总览文档；配置 world/overview.md 以免上下文单薄。

## world_fact_locked_without_keywords
summary: lockedUntil 事实没有 keywords，叙事守卫无法精准匹配；补 2–5 个区分度关键词。

## world_fact_missing_id
summary: world fact 缺少 id。补上唯一事实 id。

## world_fact_missing_text
summary: world fact 缺少 text。补上事实正文。

## world_fact_text_too_long
summary: world fact.text 超过 1024 字符。精简该事实。

## world_facts_empty
summary: world.facts 为空；补长期世界真相/规则，避免设定漂移。

## id_too_long
summary: ID 超过 16 字符。使用 1–16 字符的字母/数字/下划线/连字符。

## invalid_id
summary: ID 含非法字符。仅使用字母、数字、下划线、连字符，且 1–16 字符。

## ending_rules_missing
summary: 结局没有 rules 或 rules 为空；每个结局必须至少写 1 条规则（flag/npc/threat 原语）。

## combat_action_missing_id
summary: combatActions 中的行动缺少 id。为每个行动补上唯一 id（1–16 字符）。

## combat_action_duplicate_id
summary: combatActions 中存在重复 id。每个行动 id 必须全剧本唯一。

## combat_action_invalid_target_mode
summary: targetMode 不是 SELF、SINGLE_OPPONENT 或 ALL_OPPONENTS。改成允许值或省略。

## combat_action_invalid_requirement
summary: requirements 中的前提类型非法、缺少必需字段或组合为空。按 type 补全 statusId/hp/requirements/requirement。

## combat_action_invalid_check
summary: check 配置非法：缺少 attribute/formula、骰子公式无效、modifier 越界或 dc 为负。修正检定配置。

## combat_action_invalid_effect
summary: effects 中的效果类型/目标非法，或 ADD_STATUS/REMOVE_STATUS 缺少 statusId。修正效果定义。

## combat_action_invalid_formula
summary: condition 或 DAMAGE/HEAL 公式无法解析、类型不匹配、使用了未注册函数/未知变量，或条件中使用了骰子。改成受限 DSL 合法公式。
