# world.region

## id
stage: world_skeleton
required: true
scope: world/regions/<id>.json
summary_zh: 地区唯一 ID（建议 r_ 前缀），在地区/派系/角色 Actor ID 空间内唯一。
summary_en: Unique region id (r_ prefix recommended), unique across region/faction/character actor ids.
limit_zh: 1–16 字符，仅字母/数字/下划线/连字符
limit_en: 1-16 chars; letters/digits/underscore/hyphen
consequence_zh: 作为 entry.location、docs.regions、character.data.regionId 与 parentId 引用目标；重复/非法阻断校验
consequence_en: Referenced by entry.location, docs.regions, character regionId and parentId; duplicates/invalid ids block validation
related: fields.world.region.parentId, constraints.unique_ids, constraints.world_split_files
error: region_missing_id, duplicate_region, id_too_long, invalid_id

## name
stage: world_skeleton
required: true
scope: world/regions/<id>.json
summary_zh: 地区显示名；运行时用于位置文本匹配与层级图鉴显示。
summary_en: Region display name used for location-text matching and hierarchy display.
limit_zh: 非空，≤64 字符
limit_en: Non-empty, ≤64 chars
consequence_zh: 运行时按名称最长/最深匹配当前位置；空/超长阻断校验；避免与其它地区名称重叠
consequence_en: Runtime matches location text by deepest/longest name; empty/overlong blocks validation; avoid overlapping names
related: constraints.region_hierarchy
error: region_missing_name, region_name_too_long

## parentId
stage: world_skeleton
required: false
scope: world/regions/<id>.json
summary_zh: 可选上级地区 ID，用于构造 国家→城市→区 层级。
summary_en: Optional parent region id for hierarchy (country → city → district).
limit_zh: 必须指向另一已有地区，不得指向自己或成环
limit_en: Must reference another existing region; no self-reference or cycles
consequence_zh: 命中子地区时同时把上级地区 lore 加入上下文并在图鉴记录祖先地区；非法父级/环阻断校验
consequence_en: Matching a child also includes ancestor lore in context and codex; bad parent/cycle blocks validation
related: fields.scenario.entry.location, constraints.region_hierarchy
error: region_unknown_parent, region_parent_self, region_parent_cycle

## currency
stage: world_skeleton
required: false
scope: world/regions/<id>.json
summary_zh: 可选当地通用货币名称，仅作叙事与地区图鉴提示，不做汇率或钱包结算。
summary_en: Optional local currency name for narration and codex hints; no exchange rates or wallet.
limit_zh: ≤30 字符
limit_en: ≤30 chars
consequence_zh: 只提供背景提示；实际货币仍是普通可堆叠物品，名称需与物品一致
consequence_en: Background hint only; actual money is a normal stackable item whose name should match
related: rules.currency_items
error: region_currency_too_long

## commonKnowledge
stage: world_skeleton
required: false
scope: world/regions/<id>.json
summary_zh: 当地居民熟知的常识条目（习俗、物价、规矩、传闻、地理、危险）；建议 3–5 条。
summary_en: Facts locals know (customs, prices, rules, rumors, geography, dangers); 3-5 entries recommended.
limit_zh: 字符串数组
limit_en: Array of strings
consequence_zh: 运行时注入当地上下文和地区图鉴，公开给玩家与角色；为空给 region_common_knowledge_missing 警告
consequence_en: Injected into local context and region codex for players/characters; empty warns region_common_knowledge_missing
related: constraints.common_knowledge
error: region_common_knowledge_missing
