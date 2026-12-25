## constraints.unique_ids
category: constraint
title: ID uniqueness
summary: Regions/factions/characters share the Actor ID space; character, arc, node, clue and secret ids must be unique across the draft; duplicates trigger duplicate_* validation errors and make references ambiguous.
consequence: Duplicate ids and overlong/invalid characters block validation (duplicate_*, id_too_long, invalid_id); see rules.id_format.
related: rules.id_format, fields.world.region.id, fields.world.faction.id, fields.character.public.id, fields.arc.id, fields.character.secretEntry.id
audience: editor, author

## constraints.world_split_files
category: constraint
title: Split region/faction files
summary: world/world.json must not contain inline regions/factions arrays; write each region to world/regions/{id}.json and each faction to world/factions/{id}.json, one entity per file with no wrapper.
consequence: Prefer file name equal to entity id; inline arrays report inline_regions_unsupported / inline_factions_unsupported
related: fields.world.region.id, fields.world.faction.id, concepts.package, rules.id_format
audience: editor, author

## constraints.region_hierarchy
category: constraint
title: Region hierarchy
summary: parentId builds multi-level regions (country → city → district); parent must exist and cannot self-reference or cycle; location matching picks deepest/longest and includes ancestor lore.
body: Example: r_germany ← r_berlin (parentId=r_germany) ← r_mitte (parentId=r_berlin); at r_mitte the context includes lore from all three levels.
consequence: Missing parents, self-reference or cycles block validation (region_unknown_parent, region_parent_self, region_parent_cycle); overlapping names make matching ambiguous.
related: fields.world.region.parentId, fields.scenario.entry.location, pipeline.node_advance, constraints.common_knowledge
audience: editor, author

## constraints.common_knowledge
category: constraint
title: commonKnowledge requirement
summary: Every region and faction should have non-empty commonKnowledge (3-5 concrete facts: customs, prices, rules, rumors, geography, dangers); this is a quality/context requirement, not a blocking error.
consequence: Empty triggers only region/faction_common_knowledge_missing warnings (not blocking); common knowledge is exposed to players/characters in region/faction context and codex.
related: fields.world.region.commonKnowledge, fields.world.faction.commonKnowledge
audience: editor, author

## constraints.world_docs
category: constraint
title: World docs index
summary: world.docs.world points to the overview; docs.regions/docs.factions keys must be existing region/faction ids; docs.items defines item keys (referenced by character item.worldItem); all paths must exist inside the draft root.
body: docs example: {"world":"world/overview.md","regions":{"r_x":"world/regions/r_x.md"},"factions":{"f_x":"world/factions/f_x.md"},"items":{"key_x":"world/items/key_x.md"}}
consequence: Missing docs.world warns world_doc_missing only; unknown region/faction keys or empty item keys report errors; missing/escaping/oversized paths block validation; region docs enter context and item docs render via protagonist worldItem.
related: fields.world.docs.world, fields.world.docs.regions, fields.world.docs.factions, fields.world.docs.items, fields.character.item.worldItem, rules.items_inventory
audience: editor, author

## constraints.world_fact_locking
category: constraint
title: World fact gating
summary: facts[].lockedUntil must be an existing node id and should pair with 2-5 distinctive keywords; it unlocks at that node.
consequence: A locked fact without keywords warns world_fact_locked_without_keywords; overly broad keywords cause false blocks, narrow ones leak or cost retries
related: fields.world.fact.lockedUntil, fields.world.fact.keywords, pipeline.locked_facts, rules.narrative_guard
audience: editor, author

## constraints.character_readiness
category: constraint
title: AI-ready character card
summary: Every character (including PLAYER protagonist) should be authored as a full AI-ready card: persona, examples, 1-3 non-empty secrets, 2+ beliefs, motives, constraints, items, agenda (2-5 steps with hoursPerStep>0) and relation seeds; empty fields warn or produce flat roleplay.
consequence: The protagonist agenda is dormant while PLAYER and activates if kept as AI after replacement; do not author the protagonist as player-only prose
related: fields.character.secretData.persona, fields.character.secretData.secrets, fields.character.agenda.steps, concepts.character_model
audience: editor, author

## constraints.character_ids
category: constraint
title: Character id and control
summary: Character public.id must equal secret.id and the directory name; actor ids are unique; only scenario.playerId has control=PLAYER and other people should be AI; party ids must exist (validation does not enforce AI control, but only AI characters belong there by design).
consequence: Missing/mismatched/duplicate ids and missing/invalid control block validation; unknown party ids report unknown_party_member; playerId must point to an existing control=PLAYER character.
related: fields.character.public.id, fields.character.public.control, fields.scenario.playerId, fields.scenario.party
audience: editor, author

## constraints.secret_definition
category: constraint
title: Secret definition
summary: Each secret has a draft-unique id, non-empty text, 2-5 distinctive keywords, and knownBy including the owner with existing character ids; avoid generic words.
consequence: Missing id/text, duplicate ids or unknown knownBy block validation; overly generic keywords cause exposure false positives, narrow ones miss leaks.
related: fields.character.secretEntry.id, fields.character.secretEntry.text, fields.character.secretEntry.keywords, fields.character.secretEntry.knownBy, secrets.keywords
audience: editor, author

## constraints.relation_seeds
category: constraint
title: Relation seed file
summary: relations.jsonl has one valid JSON object per line with fixed fields source/observer/subject/topic/knownAs/knowsIdentity/knownSecretIds/attitude/text/how; unknown fields report unknown_relation_field.
consequence: Runtime log fields (to, secretId, confidence, importance, keyEvent, sourceEventId) are not part of static seed schema and must not appear in relations.jsonl; subject must exist, observer should be the owning character id
related: fields.character.relation.subject, fields.character.relation.topic
audience: editor, author

## constraints.agenda_structure
category: constraint
title: Agenda structure
summary: agenda should have 2-5 concrete steps; hoursPerStep must be >0 when set (defaults to 2 hours/step when omitted); steps may be strings or {summary, detail} objects.
consequence: hoursPerStep<=0 reports invalid_agenda_hours; missing agenda warns character_agenda_missing (non-blocking); AI agendas advance off-screen over time, while PLAYER agenda stays dormant.
related: fields.character.agenda.steps, fields.character.agenda.hoursPerStep, pipeline.agenda_offscreen
audience: editor, author

## constraints.arc_structure
category: constraint
title: Arc structure
summary: Each arc has a unique id, title, at least 1 node (positive unique ord, non-empty scene/options), endings, clues and threats; startArc must exist.
consequence: Missing nodes, non-positive/duplicate ord, missing scene/options block validation; unknown startArc reports start_arc_missing; nodes without advance conditions only warn node_advance_missing.
related: fields.arc.id, fields.arc.nodes, fields.arc.node.ord, fields.arc.option.kind, pipeline.node_advance
audience: editor, author

## constraints.arc_notes
category: constraint
title: cause.md / truth.md
summary: Each arc should include cause.md (why it happens) and truth.md (GM-only truth); when present runtime prefers them over arc.json cause/truth fields.
consequence: These documents are not validated; when present runtime prefers cause.md/truth.md over the matching arc.json fields.
related: fields.arc.cause, fields.arc.truth, concepts.public_secret
audience: editor, author

## constraints.anchors_structure
category: constraint
title: Anchor structure
summary: An anchor needs unique id, valid day/hour/minute and non-empty event; effects flags/affinity accept multiple keys; each intent has owner/goal/steps; items use name/count/worldItem.
consequence: Missing id/event, invalid time and duplicate ids block validation; effects apply automatically when due, and visible/witnessedBy control player visibility and witness records.
related: fields.world.anchor.effects, fields.world.anchorEffects.flags, fields.world.intent.owner, fields.world.itemEffect.name, pipeline.anchors
audience: editor, author

## constraints.reaction_structure
category: constraint
title: Reaction structure
summary: Reaction when combines flag/equals with eventContains/eventContainsAny; effects support flags/facts/affinity/intents/items/notice; once defaults to true.
consequence: Unknown fields inside when/effects report unknown_field; once=true fires once by default; matching uses this turn's newEvents summaries and current flags, not full narration.
related: fields.world.reaction.when, fields.world.reaction.effects, fields.world.reaction.once, pipeline.reactions
audience: editor, author

## constraints.template_usage
category: constraint
title: Template usage
summary: Template ids are unique and ≤16 chars; only data.transientBase=true templates are eligible as new_actors bases; default=true provides fallback; tags score name/role matching.
consequence: Missing/duplicate/invalid template ids block validation or fail parsing; templates without data.transientBase=true are not selected for new_actors; default/tags affect auto-selection.
related: fields.template.id, fields.template.data.transientBase, fields.template.data.default, fields.template.data.tags
audience: editor, author

## constraints.ending_structure
category: constraint
title: Ending structure
summary: Each ending needs id/text and non-empty rules; each rule needs flag/npc/threat; evidence fields must be arrays (evidenceAll array of arrays, evidenceAny string array); in is a status array.
body: Rule examples: [{"flag":"brief_delivered","evidenceAll":[["brief","box"],["hand","deliver"]]},{"npc":"Guard","in":["captured","dead"]}]
consequence: Empty rules, missing primitives, missing/duplicate id/text block validation; no endings only warns arc_endings_missing; malformed evidence/status arrays fail parsing.
related: fields.arc.ending.rules, fields.arc.endingRule.flag, rules.ending_rules, rules.evidence_rules
audience: editor, author

## constraints.threat_structure
category: constraint
title: Threat structure
summary: Each threat needs name and non-empty steps; hoursPerStep>0; places empty or same length as steps; failOutcome must exist in the same arc endings.
consequence: Invalid fields (name/steps/hoursPerStep/places/failOutcome) block validation; no threats only warns arc_threats_missing; threats advance over time and trigger failOutcome on completion.
related: fields.arc.threat.name, fields.arc.threat.steps, fields.arc.threat.failOutcome, pipeline.threat_progression
audience: editor, author

## constraints.prompt_extras_structure
category: constraint
title: promptExtras structure
summary: promptExtras allows only facts, character_agent, narrative, state, review and summarize; each non-empty value must be a relative path to an existing draft text file.
consequence: Unknown stage keys report unknown_field; missing/escaping/oversized files block validation; each stage reads only its own extension file as lower-priority extras.
related: fields.scenario.promptExtras.facts, rules.prompt_extras
audience: editor, author

## constraints.character_items
category: constraint
title: Character items
summary: Each item needs non-empty name; worldItem must match a world.docs.items key; protagonist items counts seed initial inventory on new game/reset and count<=0 are skipped; others are static.
consequence: Empty name or unknown worldItem blocks validation; protagonist items with count<=0 are skipped from initial inventory; other characters' items are static reference only.
related: fields.character.item.name, fields.character.item.worldItem, fields.character.item.count, pipeline.items_inventory
audience: editor, author

## constraints.membership_knowledge
category: constraint
title: Membership and org knowledge
summary: memberships actorId/orgId and orgKnowledge orgId/factId must reference existing objects; when clearance ≥ minClearance the world fact text enters the character's org knowledge; confidence should be 0..1.
consequence: Blank or unknown references block validation (unknown_member / unknown_membership_faction / unknown_org_reference / unknown_fact_reference); org knowledge below clearance never appears in character views.
related: fields.world.memberships, fields.world.orgKnowledge, pipeline.membership_knowledge
audience: editor, author

## constraints.extra_extension
category: constraint
title: extra slot convention
summary: Author-defined fields belong only in the fixed extra object; undefined fields outside extra report unknown_field and never enter runtime/serialization; engine ignores extra contents so never rely on it for mechanics.
consequence: Unknown fields outside extra report unknown_field and never enter serialization/runtime; extra is preserved as-is but never interpreted by validation or prompts.
related: fields.extensible.extra, concepts.author_extra, rules.unknown_fields
audience: editor, author
