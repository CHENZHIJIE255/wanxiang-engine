## text
stage: world_skeleton
scope: templates/{file}.json data.worldview[]
summary: Worldview claim text.
consequence: Cognitive background/biases

## certainty
stage: world_skeleton
scope: templates/{file}.json data.worldview[]
summary: Confidence in the worldview claim (0-1 recommended), descriptive.
limit: 0-1 recommended
consequence: Not range-validated

## falsifiable
stage: world_skeleton
scope: templates/{file}.json data.worldview[]
summary: Whether the worldview claim is falsifiable (descriptive boolean).
consequence: No automatic checks
