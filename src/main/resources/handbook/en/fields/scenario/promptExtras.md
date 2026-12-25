## facts
stage: world_docs
scope: scenario.json promptExtras
summary: Optional relative path to a prompt-extension file for the facts layer.
limit: Relative path must exist inside the draft root; text file ≤1MB
consequence: Appended at runtime inside scenario_extras priority="lower" after the facts layer prompt; cannot override hard rules; missing/escaping/oversized files block validation
related: rules.prompt_extras, constraints.prompt_extras_structure, concepts.static_runtime

## character_agent
stage: world_docs
scope: scenario.json promptExtras
summary: Optional relative path to a prompt-extension file for the character agent stage.
limit: Relative path must exist inside the draft root; text file ≤1MB
consequence: Appended at runtime inside scenario_extras priority="lower" after the character agent stage prompt; cannot override hard rules; missing/escaping/oversized files block validation
related: rules.prompt_extras, constraints.prompt_extras_structure, concepts.static_runtime

## narrative
stage: world_docs
scope: scenario.json promptExtras
summary: Optional relative path to a prompt-extension file for the narrative stage.
limit: Relative path must exist inside the draft root; text file ≤1MB
consequence: Appended at runtime inside scenario_extras priority="lower" after the narrative stage prompt; cannot override hard rules; missing/escaping/oversized files block validation
related: rules.prompt_extras, constraints.prompt_extras_structure, concepts.static_runtime

## state
stage: world_docs
scope: scenario.json promptExtras
summary: Optional relative path to a prompt-extension file for the state record stage.
limit: Relative path must exist inside the draft root; text file ≤1MB
consequence: Appended at runtime inside scenario_extras priority="lower" after the state record stage prompt; cannot override hard rules; missing/escaping/oversized files block validation
related: rules.prompt_extras, constraints.prompt_extras_structure, concepts.static_runtime

## review
stage: world_docs
scope: scenario.json promptExtras
summary: Optional relative path to a prompt-extension file for the review stage.
limit: Relative path must exist inside the draft root; text file ≤1MB
consequence: Appended at runtime inside scenario_extras priority="lower" after the review stage prompt; cannot override hard rules; missing/escaping/oversized files block validation
related: rules.prompt_extras, constraints.prompt_extras_structure, concepts.static_runtime

## summarize
stage: world_docs
scope: scenario.json promptExtras
summary: Optional relative path to a prompt-extension file for the summary stage.
limit: Relative path must exist inside the draft root; text file ≤1MB
consequence: Appended at runtime inside scenario_extras priority="lower" after the summary stage prompt; cannot override hard rules; missing/escaping/oversized files block validation
related: rules.prompt_extras, constraints.prompt_extras_structure, concepts.static_runtime
