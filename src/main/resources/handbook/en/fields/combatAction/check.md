## attribute
stage: rules
scope: scenario.json combatActions[].check
summary: Check attribute name (e.g. attack) recorded in checkLog.
limit: Non-empty string
consequence: Missing attribute blocks validation; informational for logs, it does not read actor stats automatically

## formula
stage: rules
scope: scenario.json combatActions[].check
summary: Check dice formula (NdM±K, e.g. 1d20 or 1d20+2).
limit: Non-empty; dice count/sides/modifier are bounded by DiceExpression limits
consequence: Invalid formulas block validation; the server-side DiceRoller rolls and resolves the check
related: fields.combatAction.check.dc

## dc
stage: rules
scope: scenario.json combatActions[].check
summary: Check difficulty DC, defaults to 10.
consequence: Success when total >= dc; negative values block validation
related: fields.combatAction.check.formula

## modifier
stage: rules
scope: scenario.json combatActions[].check
summary: Flat check modifier, defaults to 0.
limit: Bounded by DiceExpression modifier limits
consequence: Added to the check total; out-of-range values block validation

## reason
stage: rules
scope: scenario.json combatActions[].check
summary: Optional reason text recorded in CheckResult/logs.
consequence: Display and audit only
