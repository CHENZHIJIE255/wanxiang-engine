## id
stage: characters
scope: characters/{dir}/secret.json data.items[]
summary: Item identifier (it_ prefix recommended); keep unique within the character.
limit: Keep ≤16 chars, letters/digits/underscore
consequence: Validator does not enforce uniqueness here; runtime matches inventory by name/worldItem, not id
related: fields.character.item.name

## name
stage: characters
scope: characters/{dir}/secret.json data.items[]
summary: Item name; protagonist inventory stacks and adjusts by this name.
limit: Non-empty
consequence: Empty blocks validation; currency is also a normal item name (use one consistent name)
related: rules.currency_items, fields.character.secretData.items

## worldItem
stage: characters
scope: characters/{dir}/secret.json data.items[]
summary: Optional world.docs.items key for protagonist inventory codex description.
limit: Must match an existing world.docs.items key
consequence: Unknown key blocks validation; only protagonist inventory renders the item doc
related: fields.world.docs.items, rules.items_inventory

## count
stage: characters
scope: characters/{dir}/secret.json data.items[]
summary: Item count, default 1; protagonist items with count<=0 are skipped on start/reset.
limit: Integer
consequence: For non-protagonists count is reference data; currency uses one item name + integer count
related: rules.currency_items, constraints.character_items
