## kind
stage: arcs
scope: arcs/{dir}/arc.json nodes[].options[]
summary: Option kind: talk / investigate / push / risk, default talk.
consequence: Classifies player intent/display; other values block validation; not a hard action restriction

## text
stage: arcs
scope: arcs/{dir}/arc.json nodes[].options[]
summary: Option display text (an action the player may choose).
limit: Non-empty
consequence: Empty blocks validation; make it concrete rather than generic continue
