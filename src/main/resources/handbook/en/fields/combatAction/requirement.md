## type
stage: rules
scope: scenario.json combatActions[].requirements[]
summary: Requirement type: HAS_STATUS, LACKS_STATUS, HP_AT_LEAST, HP_AT_MOST, ALL, ANY, NOT.
limit: Allowed values HAS_STATUS, LACKS_STATUS, HP_AT_LEAST, HP_AT_MOST, ALL, ANY, NOT
consequence: Reads statusId/hp/requirements/requirement by type; invalid types or missing required fields block validation
related: fields.combatAction.requirements

## statusId
stage: rules
scope: scenario.json combatActions[].requirements[]
summary: Status ID checked by HAS_STATUS / LACKS_STATUS.
consequence: The predicate is true when that status is present/absent; a missing field blocks validation

## hp
stage: rules
scope: scenario.json combatActions[].requirements[]
summary: Non-negative HP threshold compared by HP_AT_LEAST / HP_AT_MOST.
consequence: The predicate is true when current HP is at least/at most the threshold; missing or negative values block validation

## requirements
stage: rules
scope: scenario.json combatActions[].requirements[]
summary: Child requirement list for ALL / ANY.
consequence: ALL requires every child to pass, ANY requires one child; empty lists block validation
related: fields.combatAction.requirement.type

## requirement
stage: rules
scope: scenario.json combatActions[].requirements[]
summary: Single child requirement negated by NOT.
consequence: Inverts the child predicate; a missing child blocks validation
related: fields.combatAction.requirement.type
