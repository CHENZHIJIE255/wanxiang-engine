## name
stage: world_skeleton
scope: world/world.json anchors[].effects.items[] or reactions[].effects.items[]
summary: Item name; items with the same name stack in the protagonist inventory.
limit: Non-empty
consequence: Matches existing stacks by name first and merges count; can also match by worldItem

## count
stage: world_skeleton
scope: world/world.json anchors[].effects.items[] or reactions[].effects.items[]
summary: Count delta: positive adds/stacks, negative deducts, default 1.
limit: Integer
consequence: Deducting to zero or below removes the stack
related: pipeline.items_inventory

## worldItem
stage: world_skeleton
scope: world/world.json anchors[].effects.items[] or reactions[].effects.items[]
summary: Optional world.docs.items key used for codex item description.
limit: Must match a docs.items key; omit for no codex entry
consequence: Stored on the inventory row; runtime can also match stacks by this key
related: fields.world.docs.items, rules.items_inventory
