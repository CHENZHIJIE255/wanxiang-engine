## id
stage: characters
scope: characters/{dir}/secret.json data.items[]
summary: 物品条目标识（建议 it_ 前缀）；同一角色内建议唯一。
limit: 建议 ≤16 字符，字母/数字/下划线
consequence: 校验器当前只要求建议唯一；运行时按 name/worldItem 匹配物品栏，而不是 id
related: fields.character.item.name

## name
stage: characters
scope: characters/{dir}/secret.json data.items[]
summary: 物品名称；主角物品栏按名称堆叠与增减。
limit: 非空
consequence: 为空阻断校验；货币也用普通物品名（如固定一种现金名）
related: rules.currency_items, fields.character.secretData.items

## worldItem
stage: characters
scope: characters/{dir}/secret.json data.items[]
summary: 可选：关联 world.docs.items 的 key，供主角物品栏图鉴显示说明。
limit: 必须匹配 world.docs.items 中已有 key
consequence: 未知 key 阻断校验；仅主角物品栏会显示图鉴文档
related: fields.world.docs.items, rules.items_inventory

## count
stage: characters
scope: characters/{dir}/secret.json data.items[]
summary: 物品数量，默认 1；主角开局/重置时 count<=0 的物品会被忽略。
limit: 整数
consequence: 其他角色的 count 仅作静态资料；货币用同一物品名 + 整数 count
related: rules.currency_items, constraints.character_items
