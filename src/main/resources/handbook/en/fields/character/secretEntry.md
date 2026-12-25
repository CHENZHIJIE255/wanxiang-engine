## id
stage: characters
scope: characters/{dir}/secret.json data.secrets[]
summary: Unique secret id (s_ prefix recommended), unique across the draft.
limit: Unique across the draft; readable short ids (e.g. s_x1) recommended; no 1-16 char hard limit
consequence: Referenced by knownSecretIds and runtime authorization/exposure logs; missing/duplicate blocks validation
related: constraints.secret_definition, secrets.authorization

## text
stage: characters
scope: characters/{dir}/secret.json data.secrets[]
summary: Secret text (plot-relevant truth known to the GM).
limit: Non-empty; concrete and verifiable
consequence: Visible only to authorized characters/GM; runtime learning/hard gates inspect text and keywords
related: secrets.authorization, secrets.isolation

## keywords
stage: characters
scope: characters/{dir}/secret.json data.secrets[]
summary: Keywords for leak detection/exposure matching when text reveals the secret.
limit: Array of strings; 2-5 distinctive terms of length ≥2 recommended
consequence: Normalized matching (case/full-width/punctuation-insensitive) on player input, fact text and public agent output; generic words cause false exposure; secret text of length ≥8 is also matched
related: secrets.keywords, secrets.exposure, constraints.secret_definition

## knownBy
stage: characters
scope: characters/{dir}/secret.json data.secrets[]
summary: Character ids who know this secret initially; should include the owner.
limit: Entries must be existing character ids; unknown ids block validation
consequence: One static authorization source; others may gain access via exposure/learned_secret; unlisted characters cannot see it
related: secrets.authorization, fields.character.secretEntry.id
