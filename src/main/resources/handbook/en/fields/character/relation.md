## source
stage: characters
scope: characters/{dir}/relations.jsonl line
summary: Relation record source marker; seed records normally use "seed".
consequence: Optional in static seeds; runtime logs use event/source ids; no extra validation

## observer
stage: characters
scope: characters/{dir}/relations.jsonl line
summary: Observer character id (the owning character); seeds should use this character's id.
limit: Use the owning character id; runtime validation checks subject existence, not observer
consequence: Determines whose relation/impression seed this line feeds; impressions fold lines by observer
related: constraints.relation_seeds

## subject
stage: characters
scope: characters/{dir}/relations.jsonl line
summary: Subject character id; must reference an existing character.
consequence: Unknown ids block validation; used to build impression entries and character context
related: constraints.relation_seeds

## topic
stage: characters
scope: characters/{dir}/relations.jsonl line
summary: Relation topic: about_other / attitude / reconcile / conflict / other_knows_me / learned_secret / correction, etc.
consequence: Folds in order into impression summary/attitude/keyEvents; reconcile/conflict/high-importance count as key events

## knownAs
stage: characters
scope: characters/{dir}/relations.jsonl line
summary: How the observer refers to the subject.
consequence: Stored as impression knownAs for dialogue perspective; does not change true name

## knowsIdentity
stage: characters
scope: characters/{dir}/relations.jsonl line
summary: Whether the observer knows the subject's true identity (boolean).
consequence: Used for player-known catalog checks and secret identity dialogue; does not grant secret authorization
related: secrets.authorization

## knownSecretIds
stage: characters
scope: characters/{dir}/relations.jsonl line
summary: Secret ids of the subject the observer knows (seed impression record).
limit: Array of strings
consequence: Stored in impression knowsSecretIds; does not replace runtime secretKnowledgeLog authorization
related: secrets.authorization

## attitude
stage: characters
scope: characters/{dir}/relations.jsonl line
summary: Observer attitude label toward subject (neutral/wary/friendly/trusted/hostile/afraid/suspicious, etc.).
consequence: Stored as impression attitude and shapes roleplay; seeds usually use neutral or explicit labels

## text
stage: characters
scope: characters/{dir}/relations.jsonl line
summary: Relation/impression summary text.
consequence: Enters impression summary and character context; other_knows_me lines do not rewrite the overall summary

## how
stage: characters
scope: characters/{dir}/relations.jsonl line
summary: Reason/source explanation for the relation.
consequence: Preferred over text as impression summary; also stored in keyEvent.how
