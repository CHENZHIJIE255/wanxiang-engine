## secrets.authorization
category: secret
title: Secret authorization
summary: A character can see/use a secret if they own it, are in secret.knownBy, gained it in runtime secretKnowledgeLog, or heard it via same-turn exposure.heardBy.
consequence: Unauthorized characters never receive secret text/keywords and cannot utter them; knownBy contains initial knowers only; runtime learning grants more
related: fields.character.secretEntry.knownBy, secrets.exposure, secrets.isolation
audience: editor, author

## secrets.exposure
category: secret
title: Secret exposure detection
summary: The engine scans public fact text, player input and public character agent output; keyword/long-text hits create exposures, authorize heardBy characters and log the exposure.
consequence: Player input counts as formal exposure only when the player is already authorized; otherwise it becomes an unverified claim. heardBy includes only characters who fully perceive the source and are not excluded
related: secrets.keywords, secrets.claims, pipeline.fact_visibility
audience: editor, author

## secrets.claims
category: secret
title: Unverified claims
summary: When the player says an unauthorized secret keyword, no character gains secret knowledge; an unverified claim is recorded for recent context and suspicion.
consequence: Characters treat a claim as hearsay, may doubt/demand evidence, but not as confirmed knowledge; claims follow save snapshots/rollback and clear on reset
related: secrets.exposure, pipeline.fact_stage
audience: editor, author

## secrets.keywords
category: secret
title: Secret keyword matching
summary: Secret matching normalizes NFKC width, punctuation/whitespace/zero-width split characters and case; keywords need length ≥2, and secret text length ≥8 is also matched.
consequence: Use 2-5 distinctive terms and avoid generic words that cause false positives; keywords also drive hard gates and narrative guards
related: fields.character.secretEntry.keywords, secrets.exposure, rules.narrative_guard
audience: editor, author

## secrets.isolation
category: secret
title: Secret isolation
summary: Prompt assembly, character views, output gates and reviewers isolate secrets: unauthorized characters see no secret text/keywords/true identity, and outputs leaking them are hard-rejected.
consequence: Author duty: keep secrets/unknown truths out of public data and out of unaware characters' persona/examples or you risk leakage or hard-blocked turns
related: concepts.public_secret, secrets.authorization, fields.character.secretEntry.keywords
audience: editor, author
