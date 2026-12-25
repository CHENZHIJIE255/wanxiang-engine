# character.item

## id
stage: characters
required: false
scope: characters/<dir>/secret.json data.items[]
summary_zh: 物品条目标识（建议 it_ 前缀）；同一角色内建议唯一。
summary_en: Item identifier (it_ prefix recommended); keep unique within the character.
limit_zh: 建议 ≤16 字符，字母/数字/下划线
limit_en: Keep ≤16 chars, letters/digits/underscore
consequence_zh: 校验器当前只要求建议唯一；运行时按 name/worldItem 匹配物品栏，而不是 id
consequence_en: Validator does not enforce uniqueness here; runtime matches inventory by name/worldItem, not id
related: fields.character.item.name

## name
stage: characters
required: true
scope: characters/<dir>/secret.json data.items[]
summary_zh: 物品名称；主角物品栏按名称堆叠与增减。
summary_en: Item name; protagonist inventory stacks and adjusts by this name.
limit_zh: 非空
limit_en: Non-empty
consequence_zh: 为空阻断校验；货币也用普通物品名（如固定一种现金名）
consequence_en: Empty blocks validation; currency is also a normal item name (use one consistent name)
related: rules.currency_items, fields.character.secretData.items
error: character_item_missing_name

## worldItem
stage: characters
required: false
scope: characters/<dir>/secret.json data.items[]
summary_zh: 可选：关联 world.docs.items 的 key，供主角物品栏图鉴显示说明。
summary_en: Optional world.docs.items key for protagonist inventory codex description.
limit_zh: 必须匹配 world.docs.items 中已有 key
limit_en: Must match an existing world.docs.items key
consequence_zh: 未知 key 阻断校验；仅主角物品栏会显示图鉴文档
consequence_en: Unknown key blocks validation; only protagonist inventory renders the item doc
related: fields.world.docs.items, rules.items_inventory
error: unknown_world_item

## count
stage: characters
required: false
scope: characters/<dir>/secret.json data.items[]
summary_zh: 物品数量，默认 1；主角开局/重置时 count<=0 的物品会被忽略。
summary_en: Item count, default 1; protagonist items with count<=0 are skipped on start/reset.
limit_zh: 整数
limit_en: Integer
consequence_zh: 其他角色的 count 仅作静态资料；货币用同一物品名 + 整数 count
consequence_en: For non-protagonists count is reference data; currency uses one item name + integer count
related: rules.currency_items, constraints.character_items
