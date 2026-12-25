## name
stage: characters
scope: characters/{dir}/public.json data.cover
summary: Cover name.
consequence: Used as public cover name; does not replace true name

## job
stage: characters
scope: characters/{dir}/public.json data.cover
summary: Cover occupation/identity.
consequence: Public profile only

## language
stage: characters
scope: characters/{dir}/public.json data.cover
summary: Cover language/accent description.
consequence: Helps roleplay language consistency

## appearance
stage: characters
scope: characters/{dir}/public.json data.cover
summary: Cover appearance description.
consequence: Disguise details distinct from public appearance

## documents
stage: characters
scope: characters/{dir}/public.json data.cover
summary: List of cover documents/details.
limit: Array of strings
consequence: Narrative reference only; no automatic verification mechanics
