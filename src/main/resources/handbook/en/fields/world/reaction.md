## id
stage: world_skeleton
scope: world/world.json reactions[]
summary: Reaction rule id (rx_ prefix recommended), used to remember fired once-rules.
limit: 1-16 chars; letters/digits/underscore/hyphen
consequence: Defaults to reaction_{index}; explicit stable ids ease tracing
related: pipeline.reactions

## once
stage: world_skeleton
scope: world/world.json reactions[]
summary: Whether the reaction fires only once, default true.
consequence: When true, fired ids are recorded in eventReactionsFired; false allows repeat firing
related: pipeline.reactions

## when
stage: world_skeleton
scope: world/world.json reactions[]
summary: Reaction trigger condition object (flag/equals and eventContains/eventContainsAny).
consequence: Present conditions are ANDed; no conditions means always true; text matching checks this turn's newEvents summaries only
related: fields.world.reactionWhen.flag, fields.world.reactionWhen.eventContainsAny, pipeline.reactions

## effects
stage: world_skeleton
scope: world/world.json reactions[]
summary: Effects applied when the reaction fires (including notice for internal GM hints).
consequence: Automatically applies flags/facts/affinity/intents/items; notice enters internal notices, not a player event
related: fields.world.reactionEffects.notice, fields.world.reactionEffects.flags, pipeline.reactions
