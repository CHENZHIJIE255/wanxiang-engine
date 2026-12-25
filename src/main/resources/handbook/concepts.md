# concepts

## concepts.package
category: concept
title_zh: 剧本包结构
title_en: Scenario package layout
summary_zh: 一个剧本包是标准文本文件集合：scenario.json、world/world.json 与拆分的地区和派系 JSON、characters/<id>/、arcs/<id>/、templates/ 及 world 文档。
summary_en: A scenario package is a standard text-file set: scenario.json, world/world.json plus split region/faction JSON, characters/<id>/, arcs/<id>/, templates/ and world docs.
body_zh: 文件布局：scenario.json；world/world.json；world/regions/<id>.json；world/factions/<id>.json；world/overview.md；world/regions|factions|items/*.md；characters/<dir>/{public.json,secret.json,relations.jsonl}；arcs/<dir>/arc.json（可选 cause.md/truth.md）；templates/*.json；prompts/*.txt。只允许 .json/.jsonl/.md/.txt，路径必须留在草稿根目录内。
body_en: Layout: scenario.json; world/world.json; world/regions/<id>.json; world/factions/<id>.json; world/overview.md; world/regions|factions|items/*.md; characters/<dir>/{public.json,secret.json,relations.jsonl}; arcs/<dir>/arc.json (optional cause.md/truth.md); templates/*.json; prompts/*.txt. Only .json/.jsonl/.md/.txt files are allowed and paths must stay inside the draft root.
limit_zh: 每个文本文件 ≤1MB，JSON ≤2MB；UTF-8，无注释/围栏/尾随逗号
limit_en: Each text file ≤1MB, JSON ≤2MB; UTF-8, no comments/fences/trailing commas
related: constraints.world_split_files, rules.file_limits, concepts.static_runtime
audience: editor, author

## concepts.static_runtime
category: concept
title_zh: 静态草稿 vs 运行时状态
title_en: Static draft vs runtime state
summary_zh: 草稿 JSON 只提供初始种子与规则；运行时 flags、物品栏、关系印象、秘密知识、日程进度等由引擎拥有并随回合落库。
summary_en: Draft JSON provides only initial seeds and rules; runtime flags, inventory, relation impressions, secret knowledge and agenda progress are engine-owned and persisted per turn.
consequence_zh: 静态文件写错字段会被校验拦截；运行时专用字段不能写进静态文件，写进去会被当作未知字段报错
consequence_en: Static schema errors are blocked by validation; runtime-only fields must never appear in static files and are rejected as unknown fields
related: rules.runtime_fields_forbidden, pipeline.turn, concepts.author_extra
audience: editor, author

## concepts.stage_workflow
category: concept
title_zh: 创作阶段工作流
title_en: Creation stage workflow
summary_zh: 编辑器 AI 按阶段门禁推进：需求/大纲→世界骨架→角色→支线→世界文档与细节→校验修复；每阶段结束必须汇报并等待用户确认。
summary_en: The editor AI follows stage gates: requirements/outline → world skeleton → characters → arcs → world docs/details → validation and repair; each stage ends with a report and waits for user confirmation.
related: pipeline.turn, concepts.package
audience: editor, author

## concepts.public_secret
category: concept
title_zh: 公开/秘密边界
title_en: Public/secret boundary
summary_zh: public.json 存放玩家和他人可见的公开档案；secret.json 存放 GM 专用真相、秘密、persona、物品与 agenda；relations.jsonl 是初始关系种子。
summary_en: public.json holds player/public profile; secret.json holds GM-only truth, secrets, persona, items and agenda; relations.jsonl holds seed relations.
consequence_zh: 秘密、未知秘密与真实身份不得写进 public.json 或公开 persona/examples；引擎会按授权/暴露/硬校验隔离提示词和输出
consequence_en: Secrets, unknown truths and true identity must not leak into public files or public persona/examples; engine isolates prompts/output by authorization, exposure and hard gates
related: secrets.isolation, secrets.authorization, constraints.character_ids
audience: editor, author

## concepts.world_model
category: concept
title_zh: 世界模型
title_en: World model
summary_zh: 世界由拆分地区/派系文件、world.json 的世界事实/成员关系/组织知识/锚点/反应/文档索引构成。
summary_en: The world consists of split region/faction files plus world.json world facts, memberships, org knowledge, anchors, reactions and doc index.
related: fields.world.facts, fields.world.anchors, constraints.world_split_files
audience: editor, author

## concepts.character_model
category: concept
title_zh: 角色模型
title_en: Character model
summary_zh: 每个角色是 characters/<id>/ 下的 public.json + secret.json + relations.jsonl；玩家主角也是一个完整 AI-ready 角色卡。
summary_en: Each character has public.json + secret.json + relations.jsonl under characters/<id>/; the protagonist is also a full AI-ready card.
related: constraints.character_readiness, fields.character.public.id, fields.character.secretData.persona
audience: editor, author

## concepts.arc_model
category: concept
title_zh: 支线模型
title_en: Arc model
summary_zh: 支线由节点（按 ord）、选项、结局规则、线索与时间威胁组成；节点推进与结局由引擎数据驱动。
summary_en: An arc contains nodes (ordered by ord), options, ending rules, clues and timed threats; node progression and endings are data-driven by the engine.
related: constraints.arc_structure, pipeline.node_advance, pipeline.ending_resolution
audience: editor, author

## concepts.template_model
category: concept
title_zh: 模板模型
title_en: Template model
summary_zh: templates/*.json 提供可复用的路人/NPC 基类模板与常识/世界观/说话风格；transientBase=true 的模板可被 new_actors 使用。
summary_en: templates/*.json provide reusable passerby/NPC base templates with common knowledge, worldview and voice; transientBase=true templates are used by new_actors.
related: constraints.template_usage, fields.template.data.transientBase
audience: editor, author

## concepts.author_extra
category: concept
title_zh: 作者扩展区 extra
title_en: Author extension slot extra
summary_zh: 每个模型对象都支持固定 JSON 键 extra（对象）；作者可在其中放自定义资料，引擎不解释、不参与任何机制。
summary_en: Every model object supports the fixed JSON key extra (object); authors may store custom metadata there and the engine never interprets or uses it in mechanics.
related: fields.extensible.extra, rules.unknown_fields, constraints.extra_extension
audience: editor, author
