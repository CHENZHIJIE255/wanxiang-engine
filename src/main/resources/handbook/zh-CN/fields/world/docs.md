## world
stage: world_docs
scope: world/world.json docs
summary: 世界总览 Markdown 路径（如 world/overview.md）。
limit: 相对路径，必须存在且留在草稿根目录内
consequence: 作为全局世界背景注入上下文；未配置给 world_doc_missing 警告；缺失/越界阻断校验
related: constraints.world_docs

## regions
stage: world_docs
scope: world/world.json docs
summary: 地区 ID → 地区文档相对路径的映射。
consequence: key 必须是已有地区 id；目标文档在进入该地区时注入上下文并进入图鉴
related: fields.world.region.id, constraints.world_docs

## factions
stage: world_docs
scope: world/world.json docs
summary: 派系 ID → 派系文档相对路径的映射。
consequence: key 必须是已有派系 id；文档进入对应派系上下文/图鉴
related: fields.world.faction.id, constraints.world_docs

## items
stage: world_docs
scope: world/world.json docs
summary: 物品 key → 物品文档相对路径的映射；角色物品可用 worldItem 引用这里的 key。
consequence: 主角物品栏中带 worldItem 的物品会显示对应文档；key 不能为空；未知 worldItem 阻断校验
related: fields.character.item.worldItem, rules.items_inventory, constraints.world_docs
