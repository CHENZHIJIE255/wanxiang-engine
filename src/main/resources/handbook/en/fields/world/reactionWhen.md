## flag
stage: world_skeleton
scope: world/world.json reactions[].when
summary: Condition flag name; paired with equals to check current save flags.
limit: String; optional
consequence: Current flag truthiness must equal equals (default true when omitted)
related: fields.world.reactionWhen.equals, pipeline.reactions

## equals
stage: world_skeleton
scope: world/world.json reactions[].when
summary: Expected flag value, default true; only used when flag is present.
consequence: false allows triggering when the flag is absent/false
related: fields.world.reactionWhen.flag

## eventContains
stage: world_skeleton
scope: world/world.json reactions[].when
summary: Single event-summary keyword; matches when any newEvents.summary this turn contains it.
limit: Non-empty string
consequence: Plain substring match against event summaries (case-sensitive via Java contains)

## eventContainsAny
stage: world_skeleton
scope: world/world.json reactions[].when
summary: Event-summary keyword list; any needle matching satisfies the text condition.
limit: Array of strings; multiple entries allowed
consequence: Checked together with eventContains; if no needles are present text condition is true
related: fields.world.reactionWhen.eventContains
