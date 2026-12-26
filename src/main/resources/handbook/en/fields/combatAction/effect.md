## type
stage: rules
scope: scenario.json combatActions[].effects[]
summary: Effect type: DAMAGE, HEAL, ADD_STATUS, REMOVE_STATUS.
limit: Allowed values DAMAGE, HEAL, ADD_STATUS, REMOVE_STATUS
consequence: Reads target/formula/statusId by type; invalid types block validation
related: fields.combatAction.effects

## target
stage: rules
scope: scenario.json combatActions[].effects[]
summary: Effect target: SELF or TARGET.
limit: Allowed values SELF, TARGET; defaults to TARGET for DAMAGE/ADD_STATUS/REMOVE_STATUS and SELF for HEAL
consequence: Controls target.* variable binding and effect recipient; target.* is rejected where no other target can be bound

## formula
stage: rules
scope: scenario.json combatActions[].effects[]
summary: Rule-DSL numeric formula for DAMAGE/HEAL (may use dice and actor stats).
limit: Required and must return INT/FLOAT; whitelisted functions only
consequence: Evaluated server-side and rounded to an integer effect; invalid formulas/types block validation
related: fields.combatAction.effect.type

## statusId
stage: rules
scope: scenario.json combatActions[].effects[]
summary: Status ID modified by ADD_STATUS / REMOVE_STATUS.
consequence: Missing or blank values block validation; status transitions are validated and logged by the state machine
related: fields.combatAction.effect.type
