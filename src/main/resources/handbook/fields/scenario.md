# scenario

## schemaVersion
stage: world_skeleton
required: false
scope: scenario.json
summary_zh: 剧本包格式版本，当前只支持 1；省略时按 1 处理。
summary_en: Scenario package schema version; only 1 is supported (defaults to 1 when omitted).
limit_zh: 只能写 1
limit_en: Must be 1
consequence_zh: 其他值在校验阶段阻断导入/发布
consequence_en: Other values block validation/import/publish
error: unsupported_schema_version

## language
stage: world_skeleton
required: false
scope: scenario.json
summary_zh: 剧本主语言（zh-CN 或 en），默认 zh-CN；决定运行时提示词语言。
summary_en: Primary scenario language (zh-CN or en), default zh-CN; selects runtime prompt language.
limit_zh: 只能是 zh-CN 或 en
limit_en: Only zh-CN or en
consequence_zh: 运行时事实/角色/叙事/审校提示词按该语言加载；与内容语言不一致会导致提示词错位
consequence_en: Runtime facts/character/narrative/review prompts load by this value; mismatching content language causes drift
related: rules.language
error: invalid_language

## scenarioId
stage: world_skeleton
required: false
scope: scenario.json
summary_zh: 可选剧本库 ID；发布时会覆盖为发布生成的新 ID。
summary_en: Optional scenario library id; publishing overwrites it with a newly generated id.
limit_zh: 可省略；不要在第一版手写后依赖它
limit_en: Optional; do not rely on a hand-written value after publishing
consequence_zh: 草稿值不会成为发布后 ID，不要用它做跨文件引用
consequence_en: Draft value is replaced on publish; never reference it from other files

## name
stage: world_skeleton
required: true
scope: scenario.json
summary_zh: 剧本展示名，出现在剧本库与界面标题。
summary_en: Scenario display name shown in the library and UI.
limit_zh: 非空；建议 ≤64 字符
limit_en: Non-empty; keep ≤64 chars
consequence_zh: 为空会阻断校验；发布时作为剧本初始名称
consequence_en: Empty value blocks validation; used as initial published name
error: missing_name

## version
stage: world_skeleton
required: false
scope: scenario.json
summary_zh: 作者自定义剧本版本号（如 0.1.0），仅展示/记录。
summary_en: Author-defined scenario version string (e.g. 0.1.0), informational only.
consequence_zh: 不参与引擎逻辑或存档兼容判断
consequence_en: Does not affect engine logic or save compatibility

## description
stage: world_skeleton
required: false
scope: scenario.json
summary_zh: 简短卖点/前提说明，展示在剧本库中；可写基调、时代与核心冲突。
summary_en: Short pitch/premise shown in the library; may state tone, era and core conflict.
consequence_zh: 不会自动进入角色提示词；风格要求应写进世界文档或 promptExtras
consequence_en: Not automatically injected into role-play prompts; put style guidance in world docs or promptExtras

## entry
stage: world_skeleton
required: true
scope: scenario.json
summary_zh: 开局时钟与地点（day/hour/minute/location）。
summary_en: Opening clock and location (day/hour/minute/location).
consequence_zh: 决定新开局第一回合时间、初始位置与已探索地区；重置存档回到这里
consequence_en: Sets opening turn clock, initial location and visited region; reset returns here
related: fields.scenario.entry.day, fields.scenario.entry.hour, fields.scenario.entry.minute, fields.scenario.entry.location, pipeline.turn
error: missing_entry_location, unknown_entry_location

## playerId
stage: characters
required: true
scope: scenario.json
summary_zh: 主角角色 ID，必须匹配已有角色且 control=PLAYER。
summary_en: Protagonist character id; must match an existing character with control=PLAYER.
limit_zh: 必须指向已存在角色；该角色 control 必须为 PLAYER
limit_en: Must reference an existing character; that character's control must be PLAYER
consequence_zh: 运行时作为主角，拥有唯一动态物品栏；只能有一个 PLAYER；缺失/非 PLAYER 阻断校验
consequence_en: Becomes the runtime protagonist with the only dynamic inventory; only one PLAYER is allowed; missing/non-PLAYER blocks validation
related: fields.character.public.control, constraints.character_readiness, constraints.character_ids
error: missing_player_id, missing_player_card, player_control_invalid

## startArc
stage: arcs
required: true
scope: scenario.json
summary_zh: 起始支线 ID，必须存在于 arcs/*/arc.json；开局激活该支线。
summary_en: Starting arc id existing in arcs/*/arc.json; becomes the active arc at game start.
limit_zh: 必须是已有 arc id
limit_en: Must be an existing arc id
consequence_zh: 节点推进、结局推导与威胁时钟都在该 arc 上运行；不存在阻断校验
consequence_en: Node progression, ending derivation and threat clocks run on this arc; missing id blocks validation
related: constraints.arc_structure, pipeline.node_advance, pipeline.ending_resolution
error: missing_start_arc, start_arc_missing

## party
stage: characters
required: false
scope: scenario.json
summary_zh: 可选初始 AI 同行队友角色 ID 列表。
summary_en: Optional list of initial AI companion character ids.
limit_zh: 每个元素必须是已有角色 id
limit_en: Each entry must be an existing character id
consequence_zh: 开局加入队伍并常随主角出现在场面/角色 Agent 名单中；引用未知角色阻断校验；不要把主角写进来
consequence_en: Start in the party and on-scene lists for character agents; unknown ids block validation; do not include the protagonist
related: constraints.character_ids
error: unknown_party_member

## promptExtras
stage: world_docs
required: false
scope: scenario.json
summary_zh: 可选各阶段专属提示词文件映射（固定 6 个字段）。
summary_en: Optional per-stage prompt-extension file map (six fixed fields).
consequence_zh: 按阶段追加到对应模型提示词的低优先级补充区；目标文件必须存在、留在草稿内且 ≤1MB
consequence_en: Appended as low-priority scenario extras to that stage prompt; files must exist inside the draft and be ≤1MB
related: fields.scenario.promptExtras.narrative, rules.prompt_extras, constraints.prompt_extras_structure
error: missing_file, path_escape, file_too_large, unknown_field
