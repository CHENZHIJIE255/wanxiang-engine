# world.itemEffect

## name
stage: world_skeleton
required: false
scope: world/world.json anchors[].effects.items[] or reactions[].effects.items[]
summary_zh: 物品名称；同一名称在主角物品栏中视为同一堆叠。
summary_en: Item name; items with the same name stack in the protagonist inventory.
limit_zh: 非空
limit_en: Non-empty
consequence_zh: 按名称匹配现有时先合并 count；可从 worldItem 匹配
consequence_en: Matches existing stacks by name first and merges count; can also match by worldItem

## count
stage: world_skeleton
required: false
scope: world/world.json anchors[].effects.items[] or reactions[].effects.items[]
summary_zh: 数量变化：正数添加/叠加，负数扣减，默认 1。
summary_en: Count delta: positive adds/stacks, negative deducts, default 1.
limit_zh: 整数
limit_en: Integer
consequence_zh: 扣减到 0 或以下会移除该堆叠
consequence_en: Deducting to zero or below removes the stack
related: pipeline.items_inventory

## worldItem
stage: world_skeleton
required: false
scope: world/world.json anchors[].effects.items[] or reactions[].effects.items[]
summary_zh: 可选：关联 world.docs.items 的物品 key，供图鉴显示说明。
summary_en: Optional world.docs.items key used for codex item description.
limit_zh: 必须匹配 docs.items 中的 key；未设置时不显示图鉴说明
limit_en: Must match a docs.items key; omit for no codex entry
consequence_zh: 写入物品栏条目的 worldItem 字段；运行时可辅助按 key 匹配堆叠
consequence_en: Stored on the inventory row; runtime can also match stacks by this key
related: fields.world.docs.items, rules.items_inventory
error: unknown_world_item
