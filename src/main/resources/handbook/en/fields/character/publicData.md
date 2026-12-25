## role
stage: characters
scope: characters/{dir}/public.json data
summary: Public occupation/identity (e.g. reporter, clerk).
consequence: Public role shown in prompts/roleplay; distinct from secret.trueIdentity
related: fields.character.secret.trueIdentity, concepts.public_secret

## regionId
stage: characters
scope: characters/{dir}/public.json data
summary: Optional public base/current region id existing in world/regions/*.json.
limit: Must be an existing region id or empty
consequence: Publicly known region; use secret.data.regionId for hidden true location; unknown id blocks validation
related: fields.character.secretData.regionId, fields.world.region.id

## aliases
stage: characters
scope: characters/{dir}/public.json data
summary: Optional public aliases/names used for recognition in narration.
limit: Array of strings
consequence: Public name variants in views; does not replace secret.trueName isolation

## known
stage: characters
scope: characters/{dir}/public.json data
summary: Whether the player already knows this character, default false.
consequence: When true the character appears in player-known catalogs/recorder lists; party membership, relation impressions or transient status can also make them known
related: pipeline.character_stage

## gender
stage: characters
scope: characters/{dir}/public.json data
summary: Character gender description for roleplay/display only.
consequence: No engine mechanics

## age
stage: characters
scope: characters/{dir}/public.json data
summary: Character age description for roleplay/display only.
consequence: No engine mechanics

## appearance
stage: characters
scope: characters/{dir}/public.json data
summary: Public appearance description shown in public views.
consequence: Used in narration/roleplay; hidden disguise appearance can go in cover.appearance
related: fields.character.cover.appearance

## cover
stage: characters
scope: characters/{dir}/public.json data
summary: Optional cover identity object (for undercover/disguise play).
consequence: Displays as public cover profile and grants no secrets; true identity stays in secret.trueIdentity
related: fields.character.cover.name, concepts.public_secret
