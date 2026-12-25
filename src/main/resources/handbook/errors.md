# validation errors and warnings

## anchor_event_too_long
severity: error
summary_zh: anchor.event 超过 200 字符。缩短事件描述，细节写进 effects/notice。
summary_en: anchor.event exceeds 200 characters. Shorten the event text and put details in effects/notice.
related: fields.world.anchor.event

## anchor_invalid_day
severity: error
summary_zh: anchor.day 必须 ≥1。改成合法世界日。
summary_en: anchor.day must be ≥1. Use a valid world day.
related: fields.world.anchor.day

## anchor_invalid_hour
severity: error
summary_zh: anchor.hour 必须在 0–23。改成合法小时。
summary_en: anchor.hour must be 0–23. Use a valid hour.
related: fields.world.anchor.hour

## anchor_invalid_minute
severity: error
summary_zh: anchor.minute 必须在 0–59。改成合法分钟。
summary_en: anchor.minute must be 0–59. Use a valid minute.
related: fields.world.anchor.minute

## anchor_missing_event
severity: error
summary_zh: 时间锚点缺少非空 event。补上到点时会记录/注入的事件文本。
summary_en: Time anchor is missing non-empty event. Add the event text recorded/injected when due.
related: fields.world.anchor.event

## anchor_missing_id
severity: error
summary_zh: 时间锚点缺少 id。为每个 anchor 写唯一 id（如 an_1）。
summary_en: Time anchor is missing id. Give each anchor a unique id (e.g. an_1).
related: fields.world.anchor.id

## arc_endings_missing
severity: warning
summary_zh: arc 没有 endings；建议至少写 1 个结局，否则主线无法结束。
summary_en: Arc has no endings; add at least one so the arc can finish.
related: fields.arc.endings, constraints.ending_structure

## arc_missing_id
severity: error
summary_zh: arc.json 缺少 id。补上唯一支线 id（如 a_main）。
summary_en: arc.json is missing id. Add a unique arc id (e.g. a_main).
related: fields.arc.id

## arc_missing_title
severity: error
summary_zh: arc 缺少标题。补上非空 title。
summary_en: Arc is missing a title. Add non-empty title.
related: fields.arc.title

## arc_no_nodes
severity: error
summary_zh: arc 没有任何节点。至少写 1 个节点并填写 ord/scene/options。
summary_en: Arc has no nodes. Add at least one node with ord/scene/options.
related: fields.arc.nodes, constraints.arc_structure

## arc_threats_missing
severity: warning
summary_zh: arc 没有 threats 时间压力；建议至少 1 个威胁。
summary_en: Arc has no timed threats; add at least one for time pressure.
related: fields.arc.threats, constraints.threat_structure

## clue_content_too_long
severity: error
summary_zh: 线索正文超过 512 字符。压缩成玩家可读的一条线索。
summary_en: Clue content exceeds 512 chars. Keep it concise and player-readable.
related: fields.arc.clue.content

## clue_missing_content
severity: error
summary_zh: 线索缺少内容。补上玩家可见的 content。
summary_en: Clue is missing content. Add player-visible content.
related: fields.arc.clue.content

## clue_missing_id
severity: error
summary_zh: 线索缺少 id。补上唯一线索 id（如 cl_1）。
summary_en: Clue is missing id. Add a unique clue id (e.g. cl_1).
related: fields.arc.clue.id

## clue_node_unreachable_hint
severity: warning
summary_zh: 线索绑定的节点没有任何推进条件，可能导致线索实际不可达；给该节点加推进条件。
summary_en: Clue is attached to a node with no advance condition; add one so the clue is reachable.
related: fields.arc.node.advanceAnyFlags, pipeline.clue_unlock

## clue_unknown_node
severity: error
summary_zh: 线索引用了不存在的节点（必须在同一 arc 内）。改成已有 node id。
summary_en: Clue references an unknown node (must be in the same arc). Use an existing node id.
related: fields.arc.clue.nodeId

## duplicate_anchor
severity: error
summary_zh: 锚点 id 重复。给每个 anchor 唯一 id。
summary_en: Duplicate anchor id. Give each anchor a unique id.
related: fields.world.anchor.id

## duplicate_arc
severity: error
summary_zh: 支线 id 重复。给每个 arc 唯一 id。
summary_en: Duplicate arc id. Give each arc a unique id.
related: fields.arc.id

## duplicate_character
severity: error
summary_zh: 角色 id 重复。每个角色目录使用唯一 id 且匹配 public/secret。
summary_en: Duplicate character id. Give each character directory a unique matching public/secret id.
related: fields.character.public.id

## duplicate_clue
severity: error
summary_zh: 线索 id 重复（全稿唯一）。改唯一 id。
summary_en: Duplicate clue id (must be unique across the draft). Use a unique id.
related: fields.arc.clue.id

## duplicate_ending
severity: error
summary_zh: 同一 arc 内结局 id 重复。改唯一结局 id。
summary_en: Duplicate ending id in the arc. Use a unique ending id.
related: fields.arc.ending.id

## duplicate_faction
severity: error
summary_zh: 派系 id 重复。每个派系文件使用唯一 id。
summary_en: Duplicate faction id. Use a unique id in each faction file.
related: fields.world.faction.id

## duplicate_node
severity: error
summary_zh: 节点 id 重复（全稿唯一）。改唯一节点 id。
summary_en: Duplicate node id (must be unique across the draft). Use a unique id.
related: fields.arc.node.id

## duplicate_region
severity: error
summary_zh: 地区 id 重复。每个地区文件使用唯一 id。
summary_en: Duplicate region id. Use a unique id in each region file.
related: fields.world.region.id

## duplicate_secret
severity: error
summary_zh: 秘密 id 重复（全稿唯一）。改唯一秘密 id。
summary_en: Duplicate secret id (must be unique across the draft). Use a unique id.
related: fields.character.secretEntry.id

## duplicate_world_fact
severity: error
summary_zh: 世界事实 id 重复。给每条 fact 唯一 id。
summary_en: Duplicate world fact id. Give each fact a unique id.
related: fields.world.fact.id

## empty_doc_item_key
severity: error
summary_zh: docs.items 中有空 key。删除空 key 或写有效物品 key。
summary_en: docs.items contains an empty key. Remove it or use a valid item key.
related: fields.world.docs.items

## ending_invalid_rule
severity: error
summary_zh: 结局规则缺少可识别原语；每条规则必须包含 flag、npc、threat 之一。
summary_en: Ending rule has no recognized primitive; each rule requires one of flag/npc/threat.
related: fields.arc.endingRule.flag, rules.ending_rules

## ending_missing_id
severity: error
summary_zh: 结局缺少 id。补上本 arc 内唯一结局 id。
summary_en: Ending is missing id. Add a unique ending id in the arc.
related: fields.arc.ending.id

## ending_missing_text
severity: error
summary_zh: 结局缺少 text。补上玩家可见的结局文本。
summary_en: Ending is missing text. Add player-facing ending text.
related: fields.arc.ending.text

## node_advance_missing
severity: warning
summary_zh: 节点没有推进条件；给节点加 advanceAnyFlags/advanceOnLocation/advanceAnyKeywords 之一，避免依赖模型猜测。
summary_en: Node has no advance condition; add one of advanceAnyFlags/advanceOnLocation/advanceAnyKeywords instead of relying on model judgment.
related: fields.arc.node.advanceAnyFlags, pipeline.node_advance

## node_duplicate_ord
severity: error
summary_zh: 同一 arc 内节点 ord 重复。改成唯一顺序号。
summary_en: Duplicate node ord in the arc. Use unique order numbers.
related: fields.arc.node.ord

## node_invalid_ord
severity: error
summary_zh: 节点 ord 必须为正整数。改成 ≥1 的顺序号。
summary_en: Node ord must be a positive integer. Use ≥1.
related: fields.arc.node.ord

## node_missing_id
severity: error
summary_zh: 节点缺少 id。补上唯一节点 id。
summary_en: Node is missing id. Add a unique node id.
related: fields.arc.node.id

## node_missing_scene
severity: error
summary_zh: 节点缺少 scene。补上当前场景描述。
summary_en: Node is missing scene. Add its scene description.
related: fields.arc.node.scene

## node_no_options
severity: error
summary_zh: 节点没有 options；至少写 1 个行动选项（推荐 4 个）。
summary_en: Node has no options; add at least one (4 recommended).
related: fields.arc.node.options

## option_invalid_kind
severity: error
summary_zh: 选项 kind 不是 talk/investigate/push/risk。改成允许的枚举值。
summary_en: Option kind is not talk/investigate/push/risk. Use an allowed kind.
related: fields.arc.option.kind

## option_missing_text
severity: error
summary_zh: 选项缺少 text。补上具体可执行的行动文本。
summary_en: Option is missing text. Add concrete action text.
related: fields.arc.option.text

## threat_invalid_hours
severity: error
summary_zh: threat.hoursPerStep 必须 >0。改成正的小时数。
summary_en: threat.hoursPerStep must be >0. Use a positive number of hours.
related: fields.arc.threat.hoursPerStep

## threat_missing_name
severity: error
summary_zh: 威胁缺少 name。补上非空名称并与 npc/ending 引用一致。
summary_en: Threat is missing name. Add a non-empty name consistent with npc/ending references.
related: fields.arc.threat.name

## threat_missing_steps
severity: error
summary_zh: 威胁缺少 steps。补上非空步骤列表。
summary_en: Threat is missing steps. Add a non-empty steps list.
related: fields.arc.threat.steps

## threat_places_mismatch
severity: error
summary_zh: threat.places 非空时长度必须与 steps 相等。补齐/删除 places。
summary_en: threat.places must be empty or have the same length as steps. Pad or remove places.
related: fields.arc.threat.places

## threat_unknown_outcome
severity: error
summary_zh: threat.failOutcome 引用了不存在的结局 id。改成同 arc endings 中的 id。
summary_en: threat.failOutcome references an unknown ending id. Use an ending id in the same arc.
related: fields.arc.threat.failOutcome

## character_agenda_missing
severity: warning
summary_zh: 角色没有 agenda；给角色写 2–5 步长期幕后目标，让 AI 角色/主角替换后不会静止。
summary_en: Character has no agenda; add 2-5 off-screen steps so the AI character does not stay static.
related: fields.character.agenda.steps, pipeline.agenda_offscreen

## character_beliefs_missing
severity: warning
summary_zh: 角色没有 beliefs；补 2+ 条角色信念作为认知边界和偏见。
summary_en: Character has no beliefs; add 2+ beliefs as knowledge boundaries and biases.
related: fields.character.secret.beliefs

## character_examples_missing
severity: warning
summary_zh: 角色没有 examples；补示例台词/行为以稳定角色口吻。
summary_en: Character has no examples; add example lines/behavior to stabilize voice.
related: fields.character.secretData.examples

## character_id_mismatch
severity: error
summary_zh: public.json 与 secret.json 的 id 不一致。两处改为同一角色 id。
summary_en: public.json and secret.json ids differ. Use the same character id in both.
related: fields.character.public.id, fields.character.secret.id

## character_invalid_control
severity: error
summary_zh: 角色 control 不是 PLAYER 或 AI。改成合法值（只有主角 PLAYER）。
summary_en: Character control is not PLAYER or AI. Use a valid value (only the protagonist is PLAYER).
related: fields.character.public.control

## character_item_missing_name
severity: error
summary_zh: 角色物品缺少 name。补上物品名称。
summary_en: Character item is missing name. Add the item name.
related: fields.character.item.name

## character_missing_control
severity: error
summary_zh: 角色缺少 control。写明 PLAYER（仅主角）或 AI。
summary_en: Character is missing control. Set PLAYER (protagonist only) or AI.
related: fields.character.public.control

## character_missing_id
severity: error
summary_zh: public.json 缺少 id。补上唯一角色 id。
summary_en: public.json is missing id. Add a unique character id.
related: fields.character.public.id

## character_missing_name
severity: error
summary_zh: 角色缺少 name。补上规范名。
summary_en: Character is missing name. Add the canonical name.
related: fields.character.public.name

## character_name_too_long
severity: error
summary_zh: 角色 name 超过 64 字符。缩短名称。
summary_en: Character name exceeds 64 chars. Shorten it.
related: fields.character.public.name

## character_persona_missing
severity: warning
summary_zh: 角色缺少 persona；补人格、背景、口吻与约束，避免扮演扁平。
summary_en: Character has no persona; add personality, background, voice and constraints.
related: fields.character.secretData.persona

## character_secrets_missing
severity: warning
summary_zh: 角色没有 secrets；包括主角在内建议 1–3 条具体秘密，驱动暴露与认知冲突。
summary_en: Character has no secrets; add 1-3 concrete secrets (even for the protagonist) to drive exposure and tension.
related: fields.character.secretData.secrets

## invalid_agenda_hours
severity: error
summary_zh: agenda.hoursPerStep 必须 >0。改成正数（或省略使用默认 2 小时/步）。
summary_en: agenda.hoursPerStep must be >0. Use a positive number or omit it (default 2 hours/step).
related: fields.character.agenda.hoursPerStep

## invalid_belief_certainty
severity: error
summary_zh: belief.certainty 必须在 0–1。改成该范围内的数值。
summary_en: belief.certainty must be 0–1. Use a value in range.
related: fields.character.belief.certainty

## invalid_belief_layer
severity: error
summary_zh: belief.layer 不是 CORE_WORLDVIEW/CURRENT/COMMON。改成允许值。
summary_en: belief.layer is not CORE_WORLDVIEW/CURRENT/COMMON. Use an allowed value.
related: fields.character.belief.layer

## invalid_belief_truth
severity: error
summary_zh: belief.truthValue 不是 TRUE/FALSE/UNKNOWN。改成允许值。
summary_en: belief.truthValue is not TRUE/FALSE/UNKNOWN. Use an allowed value.
related: fields.character.belief.truthValue

## invalid_relation_json
severity: error
summary_zh: relations.jsonl 某行不是合法 JSON。每行写一个 JSON 对象，无尾随逗号。
summary_en: A relations.jsonl line is not valid JSON. Write one JSON object per line without trailing commas.
related: fields.character.relation.observer

## read_failed
severity: error
summary_zh: 读取角色 relations.jsonl 失败（IO/编码/大小）。检查文件存在、UTF-8 且 ≤1MB。
summary_en: Failed to read character relations.jsonl (IO/encoding/size). Check file exists, UTF-8 and ≤1MB.
related: constraints.relation_seeds

## secret_missing_id
severity: error
summary_zh: 秘密缺少 id。补上全稿唯一秘密 id。
summary_en: Secret is missing id. Add a draft-unique secret id.
related: fields.character.secretEntry.id

## secret_missing_text
severity: error
summary_zh: 秘密缺少 text。补上具体剧情真相。
summary_en: Secret is missing text. Add concrete plot truth.
related: fields.character.secretEntry.text

## unknown_relation_field
severity: error
summary_zh: relations.jsonl 出现固定字段外的 key。静态种子只允许 source/observer/subject/topic/knownAs/knowsIdentity/knownSecretIds/attitude/text/how。
summary_en: relations.jsonl contains an unknown field. Static seeds allow only source/observer/subject/topic/knownAs/knowsIdentity/knownSecretIds/attitude/text/how.
related: fields.character.relation.subject, constraints.relation_seeds

## unknown_relation_target
severity: error
summary_zh: relations.jsonl 的 subject 指向不存在的角色。改成已有角色 id。
summary_en: relations.jsonl subject references an unknown character. Use an existing character id.
related: fields.character.relation.subject

## unknown_secret_known_by
severity: error
summary_zh: secret.knownBy 指向不存在的角色 id。改成已有角色 id（至少含拥有者）。
summary_en: secret.knownBy references an unknown character id. Use existing character ids (include the owner).
related: fields.character.secretEntry.knownBy

## file_too_large
severity: error
summary_zh: 文件超过大小限制（JSON ≤2MB，文本 ≤1MB）。拆分或压缩内容。
summary_en: File exceeds size limit (JSON ≤2MB, text ≤1MB). Split or trim content.
related: rules.file_limits, concepts.package

## missing_file
severity: error
summary_zh: docs/promptExtras 指向的文件不存在或为目录。创建文件或修正相对路径。
summary_en: A docs/promptExtras path points to a missing file or directory. Create it or fix the relative path.
related: fields.world.docs.world, rules.prompt_extras

## missing_manifest
severity: error
summary_zh: 缺少 scenario.json。草稿/剧本根目录必须有 scenario.json。
summary_en: Missing scenario.json. The draft/scenario root must contain scenario.json.
related: concepts.package

## missing_root
severity: error
summary_zh: 剧本根目录不存在。检查草稿/导入路径。
summary_en: Scenario root directory does not exist. Check draft/import path.
related: concepts.package

## parse_error
severity: error
summary_zh: JSON 解析失败：非法 JSON、字段类型不匹配或剧本包读取异常。修正 JSON/字段类型，不要使用注释、围栏或尾随逗号。
summary_en: JSON parse failed: invalid JSON, field type mismatch or package read error. Fix JSON/types; no comments, fences or trailing commas.
related: rules.file_limits, concepts.package

## path_escape
severity: error
summary_zh: 文档路径逃出草稿根目录（包含 .. 或绝对路径）。改成草稿内相对路径。
summary_en: A document path escapes the draft root (.. or absolute path). Use a relative path inside the draft.
related: rules.file_limits, constraints.world_docs

## template_missing_id
severity: error
summary_zh: 模板缺少 id。补上全稿唯一模板 id。
summary_en: Template is missing id. Add a draft-unique template id.
related: fields.template.id

## template_missing_name
severity: error
summary_zh: 模板缺少 name。补上非空模板名。
summary_en: Template is missing name. Add a non-empty template name.
related: fields.template.name

## template_name_too_long
severity: error
summary_zh: 模板 name 超过 64 字符。缩短名称。
summary_en: Template name exceeds 64 chars. Shorten it.
related: fields.template.name

## invalid_enum
severity: error
summary_zh: 枚举字段值不在允许列表（如 kind/option.kind）。改成允许值。
summary_en: An enum field is outside the allowed list (e.g. kind/option.kind). Use an allowed value.
related: fields.arc.option.kind, fields.character.public.kind

## invalid_language
severity: error
summary_zh: scenario.language 只能是 zh-CN 或 en。改成合法语言码。
summary_en: scenario.language must be zh-CN or en. Use a valid language code.
related: fields.scenario.language

## missing_entry_location
severity: error
summary_zh: scenario.entry 缺少 location。补上已有地区 id。
summary_en: scenario.entry is missing location. Add an existing region id.
related: fields.scenario.entry.location

## missing_name
severity: error
summary_zh: scenario.json 缺少 name。补上剧本名。
summary_en: scenario.json is missing name. Add the scenario name.
related: fields.scenario.name

## missing_player_card
severity: error
summary_zh: scenario.playerId 指向的角色卡不存在。先创建对应角色目录或修正 playerId。
summary_en: scenario.playerId references a missing character card. Create the character or fix playerId.
related: fields.scenario.playerId, constraints.character_ids

## missing_player_id
severity: error
summary_zh: scenario.json 缺少 playerId。补上主角角色 id。
summary_en: scenario.json is missing playerId. Add the protagonist character id.
related: fields.scenario.playerId

## missing_start_arc
severity: error
summary_zh: scenario.json 缺少 startArc。补上起始支线 id。
summary_en: scenario.json is missing startArc. Add the starting arc id.
related: fields.scenario.startArc

## player_control_invalid
severity: error
summary_zh: playerId 指向的角色 control 不是 PLAYER。确认只有主角写 control=PLAYER。
summary_en: The character referenced by playerId does not have control=PLAYER. Ensure only the protagonist uses PLAYER.
related: fields.scenario.playerId, fields.character.public.control

## start_arc_missing
severity: error
summary_zh: startArc 在 arcs 中找不到对应支线。修正 id 或创建 arc.json。
summary_en: startArc does not exist in arcs. Fix the id or create arc.json.
related: fields.scenario.startArc

## unsupported_schema_version
severity: error
summary_zh: schemaVersion 不是 1。把 scenario.json 的 schemaVersion 改为 1。
summary_en: Unsupported schemaVersion (must be 1). Set schemaVersion to 1.
related: fields.scenario.schemaVersion

## unknown_entry_location
severity: error
summary_zh: scenario.entry.location 指向不存在的地区 id。改成 world/regions/*.json 中已有 id。
summary_en: scenario.entry.location does not exist in world/regions/*.json. Use an existing region id.
related: fields.scenario.entry.location, constraints.region_hierarchy

## unknown_party_member
severity: error
summary_zh: scenario.party 引用了不存在的角色 id。改成已有 AI 角色 id。
summary_en: scenario.party references an unknown character id. Use existing AI character ids.
related: fields.scenario.party

## faction_common_knowledge_missing
severity: warning
summary_zh: 派系没有 commonKnowledge；补 3–5 条当地/内部常识。
summary_en: Faction has no commonKnowledge; add 3-5 local/insider facts.
related: fields.world.faction.commonKnowledge, constraints.common_knowledge

## faction_missing_id
severity: error
summary_zh: 派系文件缺少 id。补上唯一派系 id。
summary_en: Faction file is missing id. Add a unique faction id.
related: fields.world.faction.id

## faction_missing_name
severity: error
summary_zh: 派系缺少 name。补上派系名称。
summary_en: Faction is missing name. Add faction name.
related: fields.world.faction.name

## faction_name_too_long
severity: error
summary_zh: 派系 name 超过 64 字符。缩短名称。
summary_en: Faction name exceeds 64 chars. Shorten it.
related: fields.world.faction.name

## inline_factions_unsupported
severity: error
summary_zh: world.json 出现了内联 factions 数组。删除它，每个派系写 world/factions/<id>.json。
summary_en: world.json contains inline factions. Remove it and write each faction to world/factions/<id>.json.
related: fields.world.factions, constraints.world_split_files

## inline_regions_unsupported
severity: error
summary_zh: world.json 出现了内联 regions 数组。删除它，每个地区写 world/regions/<id>.json。
summary_en: world.json contains inline regions. Remove it and write each region to world/regions/<id>.json.
related: fields.world.regions, constraints.world_split_files

## region_common_knowledge_missing
severity: warning
summary_zh: 地区没有 commonKnowledge；补 3–5 条本地常识。
summary_en: Region has no commonKnowledge; add 3-5 local facts.
related: fields.world.region.commonKnowledge, constraints.common_knowledge

## region_currency_too_long
severity: error
summary_zh: region.currency 超过 30 字符。缩短货币名。
summary_en: region.currency exceeds 30 chars. Shorten the currency name.
related: fields.world.region.currency

## region_missing_id
severity: error
summary_zh: 地区文件缺少 id。补上唯一地区 id。
summary_en: Region file is missing id. Add a unique region id.
related: fields.world.region.id

## region_missing_name
severity: error
summary_zh: 地区缺少 name。补上地区显示名。
summary_en: Region is missing name. Add region name.
related: fields.world.region.name

## region_name_too_long
severity: error
summary_zh: 地区 name 超过 64 字符。缩短名称。
summary_en: Region name exceeds 64 chars. Shorten it.
related: fields.world.region.name

## region_parent_cycle
severity: error
summary_zh: 地区 parentId 形成循环。重新指向已有上级地区并打破环。
summary_en: Region parentId contains a cycle. Repoint to existing parents and break the cycle.
related: fields.world.region.parentId, constraints.region_hierarchy

## region_parent_self
severity: error
summary_zh: 地区 parentId 指向自己。改成上级地区 id 或留空。
summary_en: Region parentId points to itself. Use a parent region id or omit it.
related: fields.world.region.parentId

## region_unknown_parent
severity: error
summary_zh: 地区 parentId 指向不存在的地区。改成已有地区 id。
summary_en: Region parentId references an unknown region. Use an existing region id.
related: fields.world.region.parentId

## unknown_character_region
severity: error
summary_zh: 角色 regionId 指向不存在的地区。改成已有地区 id 或留空。
summary_en: Character regionId references an unknown region. Use an existing region id or leave empty.
related: fields.character.publicData.regionId, fields.character.secretData.regionId

## unknown_doc_faction
severity: error
summary_zh: docs.factions 的 key 不是已有派系 id。修正 key 或定义派系。
summary_en: docs.factions key is not an existing faction id. Fix the key or define the faction.
related: fields.world.docs.factions

## unknown_doc_region
severity: error
summary_zh: docs.regions 的 key 不是已有地区 id。修正 key 或定义地区。
summary_en: docs.regions key is not an existing region id. Fix the key or define the region.
related: fields.world.docs.regions

## unknown_fact_reference
severity: error
summary_zh: orgKnowledge.factId 指向不存在的 world fact。修正 factId。
summary_en: orgKnowledge.factId references an unknown world fact. Fix factId.
related: fields.world.orgKnowledge.factId

## unknown_field
severity: error
summary_zh: 对象中出现引擎未定义的字段。删除/改名该字段；作者自定义资料应放进固定 extra 对象。
summary_en: Object contains an engine-undefined field. Remove/rename it; put custom metadata under the fixed extra object.
related: rules.unknown_fields, fields.extensible.extra

## unknown_locked_until
severity: error
summary_zh: fact.lockedUntil 引用了不存在的 node id。改成任一 arc 中已有节点 id。
summary_en: fact.lockedUntil references an unknown node id. Use an existing node id from any arc.
related: fields.world.fact.lockedUntil

## unknown_member
severity: error
summary_zh: memberships.actorId 指向不存在的角色。修正 actorId。
summary_en: memberships.actorId references an unknown character. Fix actorId.
related: fields.world.membership.actorId

## unknown_membership_faction
severity: error
summary_zh: memberships.orgId 指向不存在的派系。修正 orgId。
summary_en: memberships.orgId references an unknown faction. Fix orgId.
related: fields.world.membership.orgId

## unknown_org_reference
severity: error
summary_zh: orgKnowledge.orgId 指向不存在的派系。修正 orgId。
summary_en: orgKnowledge.orgId references an unknown faction. Fix orgId.
related: fields.world.orgKnowledge.orgId

## unknown_template_reference
severity: error
summary_zh: 角色 templates 引用了不存在的模板 id。修正 id 或创建模板。
summary_en: Character templates reference an unknown template id. Fix the id or create the template.
related: fields.character.public.templates

## unknown_world_item
severity: error
summary_zh: 物品 worldItem 未在 world.docs.items 中定义。修正 key 或补物品文档映射。
summary_en: Item worldItem is not defined in world.docs.items. Fix the key or add the item doc mapping.
related: fields.character.item.worldItem, rules.items_inventory

## world_doc_missing
severity: warning
summary_zh: world.docs.world 未配置世界总览文档；配置 world/overview.md 以免上下文单薄。
summary_en: world.docs.world is not configured; add a world overview doc to enrich context.
related: fields.world.docs.world, constraints.world_docs

## world_fact_locked_without_keywords
severity: warning
summary_zh: lockedUntil 事实没有 keywords，叙事守卫无法精准匹配；补 2–5 个区分度关键词。
summary_en: A lockedUntil fact has no keywords, so the narrative guard cannot match precisely; add 2-5 distinctive keywords.
related: fields.world.fact.keywords, constraints.world_fact_locking

## world_fact_missing_id
severity: error
summary_zh: world fact 缺少 id。补上唯一事实 id。
summary_en: World fact is missing id. Add a unique fact id.
related: fields.world.fact.id

## world_fact_missing_text
severity: error
summary_zh: world fact 缺少 text。补上事实正文。
summary_en: World fact is missing text. Add the fact text.
related: fields.world.fact.text

## world_fact_text_too_long
severity: error
summary_zh: world fact.text 超过 1024 字符。精简该事实。
summary_en: World fact text exceeds 1024 chars. Trim it.
related: fields.world.fact.text

## world_facts_empty
severity: warning
summary_zh: world.facts 为空；补长期世界真相/规则，避免设定漂移。
summary_en: world.facts is empty; add durable world truths/rules to prevent drift.
related: fields.world.facts

## id_too_long
severity: error
summary_zh: ID 超过 16 字符。使用 1–16 字符的字母/数字/下划线/连字符。
summary_en: Id exceeds 16 chars. Use 1-16 letters/digits/underscore/hyphen.
related: rules.id_format

## invalid_id
severity: error
summary_zh: ID 含非法字符。仅使用字母、数字、下划线、连字符，且 1–16 字符。
summary_en: Id contains illegal characters. Use only letters/digits/underscore/hyphen, 1-16 chars.
related: rules.id_format
