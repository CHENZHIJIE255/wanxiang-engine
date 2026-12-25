## text
stage: characters
scope: characters/{dir}/secret.json beliefs[]
summary: Belief content (what the character thinks/believes).
limit: Non-empty
consequence: Enters character view as a knowledge boundary; runtime belief_updates may change it
related: fields.character.secret.beliefs

## layer
stage: characters
scope: characters/{dir}/secret.json beliefs[]
summary: Belief layer: CORE_WORLDVIEW / CURRENT / COMMON, default CURRENT.
consequence: Frames how the character interprets events; invalid values block validation

## certainty
stage: characters
scope: characters/{dir}/secret.json beliefs[]
summary: Confidence in the belief (0-1), default 0.7.
limit: 0-1
consequence: Out-of-range blocks validation; informs how strongly roleplay holds or questions it

## truthValue
stage: characters
scope: characters/{dir}/secret.json beliefs[]
summary: Objective truth: TRUE / FALSE / UNKNOWN, default UNKNOWN.
consequence: Separates mistaken beliefs from facts; invalid values block validation

## source
stage: characters
scope: characters/{dir}/secret.json beliefs[]
summary: Where the belief came from (who said it / where seen).
consequence: Roleplay reference; does not create facts automatically

## falsifiable
stage: characters
scope: characters/{dir}/secret.json beliefs[]
summary: Whether evidence could falsify the belief (optional boolean).
consequence: Descriptive only; no automatic checks
