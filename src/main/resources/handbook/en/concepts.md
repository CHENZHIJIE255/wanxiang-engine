## concepts.package
category: concept
title: Scenario package layout
summary: A scenario package is a standard text-file set: scenario.json, world/world.json plus split region/faction JSON, characters/{id}/, arcs/{id}/, templates/ and world docs.
body: Layout: scenario.json; world/world.json; world/regions/{id}.json; world/factions/{id}.json; world/overview.md; world/regions|factions|items/*.md; characters/{dir}/{public.json,secret.json,relations.jsonl}; arcs/{dir}/arc.json (optional cause.md/truth.md); templates/*.json; prompts/*.txt. Only .json/.jsonl/.md/.txt files are allowed and paths must stay inside the draft root.
limit: Each text file ≤1MB, JSON ≤2MB; UTF-8, no comments/fences/trailing commas
related: constraints.world_split_files, rules.file_limits, concepts.static_runtime
audience: editor, author

## concepts.static_runtime
category: concept
title: Static draft vs runtime state
summary: Draft JSON provides only initial seeds and rules; runtime flags, inventory, relation impressions, secret knowledge and agenda progress are engine-owned and persisted per turn.
consequence: Static schema errors are blocked by validation; runtime-only fields must never appear in static files and are rejected as unknown fields
related: rules.runtime_fields_forbidden, pipeline.turn, concepts.author_extra
audience: editor, author

## concepts.stage_workflow
category: concept
title: Creation stage workflow
summary: The editor AI follows stage gates: requirements/outline → world skeleton → characters → arcs → world docs/details → validation and repair; each stage ends with a report and waits for user confirmation.
related: pipeline.turn, concepts.package
audience: editor, author

## concepts.public_secret
category: concept
title: Public/secret boundary
summary: public.json holds player/public profile; secret.json holds GM-only truth, secrets, persona, items and agenda; relations.jsonl holds seed relations.
consequence: Secrets, unknown truths and true identity must not leak into public files or public persona/examples; engine isolates prompts/output by authorization, exposure and hard gates
related: secrets.isolation, secrets.authorization, constraints.character_ids
audience: editor, author

## concepts.world_model
category: concept
title: World model
summary: The world consists of split region/faction files plus world.json world facts, memberships, org knowledge, anchors, reactions and doc index.
related: fields.world.facts, fields.world.anchors, constraints.world_split_files
audience: editor, author

## concepts.character_model
category: concept
title: Character model
summary: Each character has public.json + secret.json + relations.jsonl under characters/{id}/; the protagonist is also a full AI-ready card.
related: constraints.character_readiness, fields.character.public.id, fields.character.secretData.persona
audience: editor, author

## concepts.arc_model
category: concept
title: Arc model
summary: An arc contains nodes (ordered by ord), options, ending rules, clues and timed threats; node progression and endings are data-driven by the engine.
related: constraints.arc_structure, pipeline.node_advance, pipeline.ending_resolution
audience: editor, author

## concepts.template_model
category: concept
title: Template model
summary: templates/*.json provide reusable passerby/NPC base templates with common knowledge, worldview and voice; transientBase=true templates are used by new_actors.
related: constraints.template_usage, fields.template.data.transientBase
audience: editor, author

## concepts.author_extra
category: concept
title: Author extension slot extra
summary: Every model object supports the fixed JSON key extra (object); authors may store custom metadata there and the engine never interprets or uses it in mechanics.
related: fields.extensible.extra, rules.unknown_fields, constraints.extra_extension
audience: editor, author
