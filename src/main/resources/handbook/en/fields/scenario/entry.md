## day
stage: world_skeleton
scope: scenario.json entry
summary: Opening day, default 1; runtime clock advances from here.
limit: Should be ≥1
consequence: Affects anchors due at a day/hour/minute and event dates

## hour
stage: world_skeleton
scope: scenario.json entry
summary: Opening hour (0–23), default 8.
limit: 0–23
consequence: With day/minute determines whether an anchor is immediately due

## minute
stage: world_skeleton
scope: scenario.json entry
summary: Opening minute (0–59), default 0.
limit: 0–59
consequence: Used to align timed anchors precisely

## location
stage: world_skeleton
scope: scenario.json entry
summary: Opening region id existing in world/regions/*.json; sets the protagonist's initial location.
limit: Must be an existing region id
consequence: Runtime resolves current place by region hierarchy and records visited regions; unknown id blocks validation
related: fields.world.region.id, constraints.region_hierarchy, concepts.world_model
