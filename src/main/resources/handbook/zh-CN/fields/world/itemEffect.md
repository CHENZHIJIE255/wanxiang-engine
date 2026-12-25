## name
stage: world_skeleton
scope: world/world.json anchors[].effects.items[] or reactions[].effects.items[]
summary: 物品名称；同一名称在主角物品栏中视为同一堆叠。
limit: 非空
consequence: 按名称匹配现有时先合并 count；可从 worldItem 匹配

## count
stage: world_skeleton
scope: world/world.json anchors[].effects.items[] or reactions[].effects.items[]
summary: 数量变化：正数添加/叠加，负数扣减，默认 1。
limit: 整数
consequence: 扣减到 0 或以下会移除该堆叠
related: pipeline.items_inventory

## worldItem
stage: world_skeleton
scope: world/world.json anchors[].effects.items[] or reactions[].effects.items[]
summary: 可选：关联 world.docs.items 的物品 key，供图鉴显示说明。
limit: 必须匹配 docs.items 中的 key；未设置时不显示图鉴说明
consequence: 写入物品栏条目的 worldItem 字段；运行时可辅助按 key 匹配堆叠
related: fields.world.docs.items, rules.items_inventory
