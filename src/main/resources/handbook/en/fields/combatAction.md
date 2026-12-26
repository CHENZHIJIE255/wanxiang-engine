## id
stage: rules
scope: scenario.json combatActions[]
summary: Combat action ID used for actionId submissions and log entries.
limit: 1-16 chars, letters/digits/underscore/hyphen; unique within the scenario
consequence: Missing/illegal/duplicate IDs block validation; matching a built-in ID overrides the default definition
related: fields.scenario.combatActions

## name
stage: rules
scope: scenario.json combatActions[]
summary: Display name for the action; defaults to id when omitted.
consequence: Shown in the combat panel and log only; not used by rule evaluation

## targetMode
stage: rules
scope: scenario.json combatActions[]
summary: Target mode: SELF, SINGLE_OPPONENT, or ALL_OPPONENTS.
limit: Allowed values SELF, SINGLE_OPPONENT, ALL_OPPONENTS; defaults to SELF
consequence: Controls legal target enumeration and whether target.* variables are allowed; invalid values block validation
related: fields.combatAction.condition

## requirements
stage: rules
scope: scenario.json combatActions[]
summary: Prerequisite predicates that must all pass for the action to be legal.
consequence: Unmet requirements hide the action from legal actions; submissions are still hard-validated by the engine
related: fields.combatAction.requirement.type

## condition
stage: rules
scope: scenario.json combatActions[]
summary: Optional rule-DSL boolean condition evaluated per candidate target; must return BOOL.
limit: No dice and no unregistered functions; only whitelisted functions and combat variables
consequence: Compile/type errors or failed checks block validation/action; the condition must return BOOL
related: fields.combatAction.targetMode

## check
stage: rules
scope: scenario.json combatActions[]
summary: Optional check configuration (attribute, dice formula, DC, modifier, reason).
consequence: The server-side DiceRoller rolls and writes checkLog; failure still consumes the turn
related: fields.combatAction.check.formula

## effects
stage: rules
scope: scenario.json combatActions[]
summary: Effects applied when the check succeeds (or when no check is configured).
consequence: Effects are validated and applied in order by the combat state machine; damage/heal formulas are evaluated server-side
related: fields.combatAction.effect.type
