## regionId
stage: characters
scope: characters/{dir}/secret.json data
summary: Optional true region id in GM truth, for hidden location.
limit: Must exist in world/regions/*.json
consequence: Represents the character's true region overriding public regionId; unknown id blocks validation
related: fields.character.publicData.regionId

## persona
stage: characters
scope: characters/{dir}/secret.json data
summary: Personality, background, voice and constraints (markdown allowed); non-empty is part of AI-ready card guidance.
limit: Keep concise; prompt views truncate long text around 700 chars
consequence: Injected into the character's own roleplay prompt and GM view; never include secrets the character doesn't know; empty warns character_persona_missing
related: fields.character.secretData.examples, constraints.character_readiness

## examples
stage: characters
scope: characters/{dir}/secret.json data
summary: Example lines/behavior (recommended); non-empty is part of AI-ready guidance.
limit: Keep ≤450 chars focused on voice/attitude/knowledge limits
consequence: Injected into roleplay prompts to stabilize voice; never include unknown secrets; empty warns character_examples_missing
related: fields.character.secretData.persona, constraints.character_readiness

## secrets
stage: characters
scope: characters/{dir}/secret.json data
summary: Character secret list (even the protagonist should have some; empty triggers a validation warning).
consequence: Visible to owner, knownBy and runtime-authorized characters; keywords drive exposure detection and hard gates; empty warns character_secrets_missing
related: fields.character.secretEntry.id, fields.character.secretEntry.keywords, secrets.authorization, constraints.character_readiness

## stats
stage: characters
scope: characters/{dir}/secret.json data
summary: Free-form character stats map (e.g. hp/stability) for display/roleplay; no engine calculations.
limit: Object map(string, any); arbitrary keys, numeric values recommended
consequence: Included in character data views; no automatic combat/checks
related: rules.dynamic_maps

## items
stage: characters
scope: characters/{dir}/secret.json data
summary: Character items; the protagonist's items become the initial inventory on new game/reset.
consequence: Only the protagonist has runtime inventory; other characters' items are static reference; handoffs use narrative/deltas; protagonist items with count<=0 are skipped at start
related: fields.character.item.name, constraints.character_items, pipeline.items_inventory

## abilities
stage: characters
scope: characters/{dir}/secret.json data
summary: Character abilities/skills list.
limit: Array of strings
consequence: Reference data in character prompts; no automatic check mechanics

## motives
stage: characters
scope: characters/{dir}/secret.json data
summary: Character motives object (ultimate/arc/current).
consequence: ultimate/current text enters character prompts to steer behavior; weight/urgency are descriptive weights
related: fields.character.motives.ultimate, fields.character.motive.text

## constraints
stage: characters
scope: characters/{dir}/secret.json data
summary: Character behavioral constraints (taboos, knowledge limits).
limit: Array of strings
consequence: Injected into character prompts to constrain behavior; empty reduces voice stability without a validation error
related: fields.character.secretData.persona

## agenda
stage: characters
scope: characters/{dir}/secret.json data
summary: Character long-term off-screen agenda and steps; empty triggers a validation warning.
consequence: For AI characters off-screen/not engaged, steps advance over time by hoursPerStep and create off-screen events; the PLAYER protagonist's agenda is dormant until replaced by AI
related: fields.character.agenda.hoursPerStep, fields.character.agenda.steps, pipeline.agenda_offscreen
