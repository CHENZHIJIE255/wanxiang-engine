## rules.unknown_fields
category: rule
title: Unknown field rule
summary: Engine model fields are fixed and typed; an undefined key anywhere reports unknown_field and blocks validation, and is never serialized into runtime.
consequence: Put author metadata in the fixed extra object; typos outside it are never silently swallowed
related: fields.extensible.extra, constraints.extra_extension
audience: editor, author

## rules.dynamic_maps
category: rule
title: Dynamic-key maps
summary: Some fixed fields are maps with author-defined keys: effects.flags/affinity, docs.regions/factions/items, stats, template.data.values; key/value types are typed.
consequence: flags key=flag name, value=boolean; affinity key=character name/id, value=number; docs key=existing id/item key, value=path; stats/values arbitrary but uncomputed
related: fields.world.anchorEffects.flags, fields.world.anchorEffects.affinity, fields.world.docs.regions, fields.character.secretData.stats, fields.template.data.values
audience: editor, author

## rules.file_limits
category: rule
title: File limits
summary: Only .json/.jsonl/.md/.txt files; JSON must be valid UTF-8 with no comments/markdown fences/trailing commas; JSON ≤2MB, text ≤1MB; paths must not escape draft root.
related: concepts.package
audience: editor, author

## rules.id_format
category: rule
title: ID format
summary: Ids for world facts/templates/characters/arcs/nodes/clues/anchors are 1-16 chars of letters, digits, underscore or hyphen; name/title ≤64, fact text ≤1024, clue content ≤512.
related: constraints.unique_ids, constraints.world_split_files
audience: editor, author

## rules.runtime_fields_forbidden
category: rule
title: Runtime-only fields forbidden
summary: scheduled_events, anchorsFired, actorGoals, pendingProposals, privateMessages, secretClaims, sideQuests, gates and similar are runtime-owned; writing them in static drafts fails unknown_field.
consequence: Static files hold seeds/rules only; runtime AI submits proposals via deltas which the engine validates and applies
related: fields.extensible.extra, concepts.static_runtime
audience: editor, author

## rules.currency_items
category: rule
title: Currency and items
summary: There is no separate wallet: currency is a normal stackable item (one consistent name + integer count), adjusted by deltas.items by name; only the protagonist has runtime inventory.
consequence: Put prices/currency usage in region docs/commonKnowledge and scenario pitch/promptExtras; NPC items are static; trades/handoffs use narration and model deltas
related: fields.character.item.name, fields.character.item.count, pipeline.items_inventory, rules.items_inventory
audience: editor, author

## rules.items_inventory
category: rule
title: Inventory rules
summary: Protagonist initial inventory comes from protagonist secret.items with count>0 (merged by name); runtime adjusts only the protagonist side by item name/count/worldItem; item docs link via worldItem to docs.items.
consequence: Stacks are removed at count≤0; avoid hidden NPC inventory puzzles; worldItem must exist (else unknown_world_item)
related: fields.character.secretData.items, fields.world.docs.items, fields.world.itemEffect.worldItem
audience: editor, author

## rules.ending_rules
category: rule
title: Ending rules
summary: Ending rules use flag/npc/threat primitives; each rule needs at least one primitive; match=all requires all rules, any requires one; endings evaluate in order with first match winning.
consequence: flag may add equals and evidenceAll/evidenceAny; npc uses in list; threat uses completed; rule objects are typed EndingRuleDef and reject unknown fields
related: fields.arc.ending.rules, pipeline.ending_resolution, rules.evidence_rules
audience: editor, author

## rules.evidence_rules
category: rule
title: Evidence rules
summary: evidenceAll is its array of keyword groups (at least one match per group); evidenceAny is a keyword array (any match); if both are present both must pass; without evidence the flag is trusted by default.
consequence: Ending flags whose declared evidence does not match this turn's evidence text are filtered out; advanceAnyKeywords also matches narration/facts/events while skipping negated same-clause hits
related: fields.arc.endingRule.evidenceAll, fields.arc.endingRule.evidenceAny, fields.arc.node.advanceAnyKeywords, pipeline.apply_stage
audience: editor, author

## rules.narrative_guard
category: rule
title: Narrative text guard
summary: Narrative and sanitization check normalized keywords for locked facts, secrets and true names, hard-rejecting and retrying/rewriting to prevent early leaks.
consequence: Author keywords determine guard precision; generic words cause false blocks, while a locked fact without keywords matches its whole text (easy to bypass/forget)
related: pipeline.locked_facts, fields.world.fact.keywords, secrets.keywords
audience: editor, author

## rules.prompt_extras
category: rule
title: promptExtras extension prompts
summary: scenario.promptExtras allows only facts/character_agent/narrative/state/review/summarize fields; values are relative paths to existing draft text files (≤1MB).
consequence: Appended at runtime inside scenario_extras priority="lower" after the stage prompt; cannot override core rules; unknown stage keys report unknown_field
related: fields.scenario.promptExtras, constraints.prompt_extras_structure
audience: editor, author

## rules.language
category: rule
title: Language rule
summary: scenario.language must be zh-CN or en and selects runtime prompt language; authoring target language is decided by editor draft language.
related: fields.scenario.language
audience: editor, author
