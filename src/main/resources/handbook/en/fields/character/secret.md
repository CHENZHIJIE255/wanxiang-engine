## id
stage: characters
scope: characters/{dir}/secret.json
summary: Character id; must exactly equal public.json.id.
limit: 1-16 chars; letters/digits/underscore/hyphen
consequence: Mismatch blocks validation; identifies the character alongside public id
related: fields.character.public.id, constraints.character_ids

## trueName
stage: characters
scope: characters/{dir}/secret.json
summary: True name (GM-only); falls back to public.name at runtime when omitted.
consequence: Protected from leaking into unaware characters' context; respect isolation in prompts and secrets
related: fields.character.public.publicName, concepts.public_secret

## trueIdentity
stage: characters
scope: characters/{dir}/secret.json
summary: True identity description (GM-only), e.g. undercover role/background.
consequence: Visible in the character's private view and GM truth, not in public profile
related: fields.character.publicData.role, concepts.public_secret

## data
stage: characters
scope: characters/{dir}/secret.json
summary: Private character profile (persona/examples/secrets/stats/items/abilities/motives/constraints/agenda/regionId).
consequence: GM and character-self only; holds secrets/persona and must never be placed in public.json
related: fields.character.secretData.persona, fields.character.secretData.secrets, concepts.public_secret

## beliefs
stage: characters
scope: characters/{dir}/secret.json
summary: Character beliefs (2+ recommended; empty triggers a validation warning).
consequence: Included in character views as knowledge boundaries/biases; runtime can update via belief_updates; empty warns character_beliefs_missing
related: fields.character.belief.text, constraints.character_readiness
