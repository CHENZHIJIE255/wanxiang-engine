## id
stage: characters
scope: characters/{dir}/public.json
summary: Unique character id (c_ prefix recommended); must equal secret.json.id and the character directory name.
consequence: Referenced by scenario.playerId/party, relations.subject, secret.knownBy and memberships.actorId; if it matches playerId, control must be PLAYER
related: fields.character.secret.id, constraints.character_ids, constraints.unique_ids

## name
stage: characters
scope: characters/{dir}/public.json
summary: Canonical character name (true/main name).
consequence: Used for identification, event/relation references and prompts; empty/overlong blocks validation

## publicName
stage: characters
scope: characters/{dir}/public.json
summary: Name others use publicly for the character; defaults to name.
consequence: Used in public views and dialogue; does not hide the canonical name (true name belongs in secret.trueName)
related: fields.character.secret.trueName, concepts.public_secret

## kind
stage: characters
scope: characters/{dir}/public.json
summary: Actor kind; human character files must use INDIVIDUAL (the default).
consequence: Use INDIVIDUAL for character directories; runtime uses this to treat the actor as an individual character agent participant
related: concepts.character_model

## control
stage: characters
scope: characters/{dir}/public.json
summary: Control type: only the protagonist referenced by scenario.playerId is PLAYER; all other characters are AI.
consequence: PLAYER receives player input and has the only dynamic inventory; AI characters run character agents, agendas and attitudes; other values block validation
related: fields.scenario.playerId, constraints.character_ids

## templates
stage: characters
scope: characters/{dir}/public.json
summary: Optional template ids bound to the character, referencing ids in templates/*.json.
limit: Each entry must be an existing template id
consequence: Templates provide cultural/era common sense and worldview constraints in character views; unknown ids block validation
related: fields.template.id, constraints.template_usage

## data
stage: characters
scope: characters/{dir}/public.json
summary: Public character profile object (role/regionId/aliases/known/gender/age/appearance/cover).
consequence: Enters public views and character/world context; never put secrets or true identity here
related: fields.character.publicData.role, concepts.public_secret, constraints.character_ids
