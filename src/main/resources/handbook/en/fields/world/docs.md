## world
stage: world_docs
scope: world/world.json docs
summary: World overview Markdown path (e.g. world/overview.md).
limit: Relative path that must exist inside the draft root
consequence: Injected as global world background; missing config warns world_doc_missing; missing/escaping file blocks validation
related: constraints.world_docs

## regions
stage: world_docs
scope: world/world.json docs
summary: Map of region id → relative region document path.
consequence: Keys must be existing region ids; docs enter context/codex when in that region
related: fields.world.region.id, constraints.world_docs

## factions
stage: world_docs
scope: world/world.json docs
summary: Map of faction id → relative faction document path.
consequence: Keys must be existing faction ids; docs inform faction context/codex
related: fields.world.faction.id, constraints.world_docs

## items
stage: world_docs
scope: world/world.json docs
summary: Map of item key → relative item document path; character items reference keys via worldItem.
consequence: Protagonist inventory items with matching worldItem render this doc; keys must be non-empty; unknown worldItem references block validation
related: fields.character.item.worldItem, rules.items_inventory, constraints.world_docs
