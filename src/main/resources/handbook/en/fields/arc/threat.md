## name
stage: arcs
scope: arcs/{dir}/arc.json threats[]
summary: Threat name; matches character names in npc_status and endingRule.threat references.
limit: Non-empty
consequence: Empty blocks validation; freezes/evaluation references need matching name

## steps
stage: arcs
scope: arcs/{dir}/arc.json threats[]
summary: Threat progression steps (non-empty); each step advances with time.
limit: Non-empty array; strings or objects per entry
consequence: Advances by hoursPerStep and triggers failOutcome at final step; step text feeds events/notices
related: pipeline.threat_progression

## hoursPerStep
stage: arcs
scope: arcs/{dir}/arc.json threats[]
summary: Game hours per threat step, default 2.0; must be >0.
limit: >0
consequence: <=0 blocks validation; accumulated as game time passes each turn and advances when reached
related: pipeline.threat_progression

## failOutcome
stage: arcs
scope: arcs/{dir}/arc.json threats[]
summary: Ending id triggered when all steps complete; must exist in the same arc.
limit: Must be an ending id in this arc
consequence: On completion the engine writes that ending and marks arc DONE; unknown id blocks validation; defaults to e1 when omitted
related: fields.arc.ending.id, pipeline.threat_progression

## places
stage: arcs
scope: arcs/{dir}/arc.json threats[]
summary: Optional place per step; when non-empty its length must equal steps length.
limit: Empty array or same length as steps
consequence: Indexed by current step for threat location/notices; length mismatch blocks validation
related: fields.arc.threat.steps
