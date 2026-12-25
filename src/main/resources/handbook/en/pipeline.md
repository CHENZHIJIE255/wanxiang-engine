## pipeline.turn
category: pipeline
title: Turn pipeline (author view)
summary: Each turn: player action → facts/events → on-scene character agents → narration → record/review → short transaction apply; failed review or invalid output blocks the whole turn from persisting.
body: Five stages: 1) facts GM parses action, advances time, emits public facts and deltas; 2) on-scene character agents react only from known secrets/beliefs/memories and emit proposals/messages; 3) narration writes story/options; 4) recorder emits structured deltas and reviewer checks/patches with a second review; 5) engine applies node advance, threats/agendas, events, anchors/reactions, inventory, secret exposure and persists. LLM calls stay outside the transaction; the transaction applies state only.
consequence: Author consequences: static fields decide who sees what, when things advance/unlock and who changes from time or secret exposure; never write runtime state as static fields
related: pipeline.fact_stage, pipeline.character_stage, pipeline.narrative_stage, pipeline.review_stage, pipeline.apply_stage
audience: editor, author

## pipeline.fact_stage
category: pipeline
title: Fact stage
summary: The facts-layer GM reads context, interprets player action and emits public facts, time advancement and deltas; it may use limited read-only queries.
consequence: perceived_by/visible in facts control who hears/sees; unauthorized player keywords become unverified claims without granting knowledge
related: pipeline.fact_visibility, secrets.claims, pipeline.locked_facts
audience: editor, author

## pipeline.character_stage
category: pipeline
title: Character stage
summary: Character agents run only for on-scene/relevant AI characters; each sees public facts, authorized secrets, beliefs, memories and items from their own perspective.
consequence: Character output is hard-gated against leaks, unauthorized secrets and unsupported learning; agents may propose relation updates, goals, private messages and agenda advance; the engine decides whether proposals apply
related: secrets.isolation, pipeline.agenda_offscreen, pipeline.reactions
audience: editor, author

## pipeline.narrative_stage
category: pipeline
title: Narrative stage
summary: The narrative stage writes player-facing story/options and hard-rejects narration/options that hit keywords of still-locked world facts, forcing a rewrite.
consequence: Locked facts must not appear in narration/options before unlock; repeated violations trigger retry/failure instead of leaking
related: pipeline.locked_facts, rules.narrative_guard
audience: editor, author

## pipeline.review_stage
category: pipeline
title: Record and review stage
summary: The recorder turns narration into structured deltas; reviewers check fact/narration/state consistency and patch, with a second review after rewrites.
consequence: Review failure/empty output blocks persistence (fail-closed); clear author contracts and evidence design reduce repeated failures
related: rules.evidence_rules, pipeline.apply_stage
audience: editor, author

## pipeline.apply_stage
category: pipeline
title: State apply stage
summary: The engine applies deltas in a short transaction: affinity/items/flags/beliefs/new actors/intents/reactions/NPC status/party/location/side quests; then node advance, threats/agendas, anchors and scheduled events.
consequence: Event reactions fire after flags/affinity; ending flags without evidence are filtered out; narrative flags should be evidenced in the turn
related: pipeline.ending_resolution, pipeline.threat_progression, pipeline.anchors, rules.evidence_rules
audience: editor, author

## pipeline.fact_visibility
category: pipeline
title: Fact visibility
summary: Each runtime fact carries actor, visible (full/partial/...) and perceived_by; visibility determines who hears/sees and exposure heardBy.
consequence: For secret scenes, include everyone present and able to perceive in perceived_by or exposure won't propagate; partial facts expose only player_sees
related: secrets.exposure, secrets.authorization, pipeline.fact_stage
audience: editor, author

## pipeline.locked_facts
category: pipeline
title: Locked facts
summary: A world fact with lockedUntil pointing at a node stays locked until the active arc's node progression reaches that node.
consequence: Before unlock the fact is listed to the GM as locked, but narration/options hitting its keywords (or full text if no keywords) are hard-rejected and rewritten; after unlock it enters context normally
related: fields.world.fact.lockedUntil, fields.world.fact.keywords, rules.narrative_guard, pipeline.node_advance
audience: editor, author

## pipeline.node_advance
category: pipeline
title: Node advancement
summary: The active arc advances nodes by ord when any of advanceAnyFlags, advanceOnLocation or advanceAnyKeywords matches, or the model sets advance=true.
consequence: advanceAnyFlags checks save flags; advanceOnLocation matches location text/region hierarchy; advanceAnyKeywords matches turn evidence and skips negated same-clause occurrences; conditions OR together
related: fields.arc.node.advanceAnyFlags, fields.arc.node.advanceOnLocation, fields.arc.node.advanceAnyKeywords, pipeline.ending_resolution
audience: editor, author

## pipeline.ending_resolution
category: pipeline
title: Ending resolution
summary: After state apply each turn, ending rules are evaluated in list order; the first matching ending wins and marks the active arc DONE; otherwise play continues.
consequence: Rule primitives: flag (optional equals/evidence), npc (in status list), threat (completed); match=all by default, any for any rule; threat completion also writes failOutcome directly
related: fields.arc.ending.rules, rules.ending_rules, pipeline.threat_progression
audience: editor, author

## pipeline.threat_progression
category: pipeline
title: Threat progression
summary: Threats advance automatically with game time: one step per accumulated hoursPerStep; completing all steps triggers failOutcome and marks the arc DONE.
consequence: Freezes when the matching character name is captured/dead; left does not freeze; each non-final step creates a world event/notice
related: fields.arc.threat.hoursPerStep, fields.arc.threat.failOutcome, fields.arc.threat.places
audience: editor, author

## pipeline.agenda_offscreen
category: pipeline
title: Off-screen agenda
summary: Each AI character may advance secret.data.agenda steps over time while off-screen by hoursPerStep, creating character-only off-screen events and memories.
consequence: Pauses auto-advance while on-scene/engaged (agent may advance one step); captured/dead freeze, left continues; PLAYER agenda is dormant and activates if replaced by AI
related: fields.character.agenda.steps, fields.character.agenda.hoursPerStep, constraints.agenda_structure
audience: editor, author

## pipeline.anchors
category: pipeline
title: Timed anchors
summary: world.anchors are authored timed events: fire once when the runtime clock reaches day/hour/minute, record an event, apply effects and inject a context notice.
consequence: visible defaults true; false hides from player and removes protagonist witness; witnessedBy drives witness records; missEffect/notice are GM hints; effects apply immediately; runtime one-off events use deltas.scheduled_events, never static files
related: fields.world.anchor.effects, fields.world.anchor.visible, fields.world.anchor.witnessedBy, constraints.anchors_structure
audience: editor, author

## pipeline.reactions
category: pipeline
title: Event reactions
summary: world.reactions apply effects when this turn's newEvents summaries/flags satisfy when; once=true by default fires only once.
consequence: Matching uses this turn's newEvents summaries, not full narration; fired once-rules are recorded in eventReactionsFired; notice is internal GM only; effects support flags/facts/affinity/intents/items
related: fields.world.reaction.when, fields.world.reaction.effects, fields.world.reaction.once, constraints.reaction_structure
audience: editor, author

## pipeline.clue_unlock
category: pipeline
title: Clue unlock
summary: Clues bind to a node in the same arc; when the player reaches that node, the clue unlocks into player clues/context.
consequence: Clue content must be player-visible and concise; clues on nodes without advance conditions warn clue_node_unreachable_hint
related: fields.arc.clue.nodeId, fields.arc.clue.content, fields.arc.node.advanceAnyKeywords
audience: editor, author

## pipeline.items_inventory
category: pipeline
title: Items and inventory
summary: Only the protagonist has runtime inventory; protagonist secret.items seed initial inventory on new game/reset; other characters' items are static reference.
consequence: Runtime deltas.items/effect items adjust/stack by item name for the protagonist only; NPC handoffs are narrative; worldItem links docs.items for codex; count<=0 protagonist items are skipped at start and stacks are removed at <=0
related: fields.character.secretData.items, fields.character.item.count, fields.world.itemEffect.name, rules.items_inventory
audience: editor, author

## pipeline.membership_knowledge
category: pipeline
title: Organization knowledge
summary: A character's memberships.clearance compared with orgKnowledge.minClearance decides which faction-held world fact texts appear in their org knowledge.
consequence: Multiple memberships union their visible knowledge; below-clearance facts never appear; unknown actor/faction ids block validation
related: fields.world.membership.clearance, fields.world.orgKnowledge.minClearance, constraints.membership_knowledge
audience: editor, author
