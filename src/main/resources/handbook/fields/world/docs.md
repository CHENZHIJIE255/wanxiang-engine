# world.docs

## world
stage: world_docs
required: false
scope: world/world.json docs
summary_zh: 世界总览 Markdown 路径（如 world/overview.md）。
summary_en: World overview Markdown path (e.g. world/overview.md).
limit_zh: 相对路径，必须存在且留在草稿根目录内
limit_en: Relative path that must exist inside the draft root
consequence_zh: 作为全局世界背景注入上下文；未配置给 world_doc_missing 警告；缺失/越界阻断校验
consequence_en: Injected as global world background; missing config warns world_doc_missing; missing/escaping file blocks validation
related: constraints.world_docs
error: world_doc_missing, missing_file, path_escape

## regions
stage: world_docs
required: false
scope: world/world.json docs
summary_zh: 地区 ID → 地区文档相对路径的映射。
summary_en: Map of region id → relative region document path.
consequence_zh: key 必须是已有地区 id；目标文档在进入该地区时注入上下文并进入图鉴
consequence_en: Keys must be existing region ids; docs enter context/codex when in that region
related: fields.world.region.id, constraints.world_docs
error: unknown_doc_region, missing_file, path_escape

## factions
stage: world_docs
required: false
scope: world/world.json docs
summary_zh: 派系 ID → 派系文档相对路径的映射。
summary_en: Map of faction id → relative faction document path.
consequence_zh: key 必须是已有派系 id；文档进入对应派系上下文/图鉴
consequence_en: Keys must be existing faction ids; docs inform faction context/codex
related: fields.world.faction.id, constraints.world_docs
error: unknown_doc_faction, missing_file, path_escape

## items
stage: world_docs
required: false
scope: world/world.json docs
summary_zh: 物品 key → 物品文档相对路径的映射；角色物品可用 worldItem 引用这里的 key。
summary_en: Map of item key → relative item document path; character items reference keys via worldItem.
consequence_zh: 主角物品栏中带 worldItem 的物品会显示对应文档；key 不能为空；未知 worldItem 阻断校验
consequence_en: Protagonist inventory items with matching worldItem render this doc; keys must be non-empty; unknown worldItem references block validation
related: fields.character.item.worldItem, rules.items_inventory, constraints.world_docs
error: empty_doc_item_key, missing_file, path_escape
