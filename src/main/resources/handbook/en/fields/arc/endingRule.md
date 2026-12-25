## flag
stage: arcs
scope: arcs/{dir}/arc.json endings[].rules[]
summary: Flag primitive: evaluate a flag in save flags.
limit: Non-empty flag name; each rule should use only one primitive among flag/npc/threat
consequence: Rule passes when the flag is truthy (or equals equals); flag rules may add evidence keywords for support
related: fields.arc.endingRule.equals, fields.arc.endingRule.evidenceAll, rules.evidence_rules, pipeline.ending_resolution

## equals
stage: arcs
scope: arcs/{dir}/arc.json endings[].rules[]
summary: Expected flag value; defaults to requiring flag true when omitted.
consequence: false can trigger when flag is false/unset
related: fields.arc.endingRule.flag

## evidenceAll
stage: arcs
scope: arcs/{dir}/arc.json endings[].rules[]
summary: Evidence keyword groups: at least one keyword in each group must match for the flag to count.
limit: array(array(string)); e.g. [["key","brass"],["hand","give"]]
consequence: Substring-matches narration/player/event evidence; ending flags lacking this turn's evidence are filtered out by the engine; legacy flat string arrays are no longer accepted (parse_error)
related: fields.arc.endingRule.evidenceAny, rules.evidence_rules

## evidenceAny
stage: arcs
scope: arcs/{dir}/arc.json endings[].rules[]
summary: Evidence keyword list: any matched keyword satisfies flag evidence.
limit: array(string)
consequence: When both evidenceAny and evidenceAll are set, both must pass; legacy single string is no longer accepted (parse_error)
related: fields.arc.endingRule.evidenceAll, rules.evidence_rules

## npc
stage: arcs
scope: arcs/{dir}/arc.json endings[].rules[]
summary: NPC primitive: checks a character's runtime status by name.
limit: Character name (must match npc_status key)
consequence: Use with in to test captured/dead/left/free; missing status is free
related: fields.arc.endingRule.in

## in
stage: arcs
scope: arcs/{dir}/arc.json endings[].rules[]
summary: Allowed statuses for the npc primitive (captured/dead/left/free).
limit: array(string), e.g. ["captured","dead"]
consequence: Passes when current npc status equals any entry; JSON key remains in (typed field)
related: fields.arc.endingRule.npc

## threat
stage: arcs
scope: arcs/{dir}/arc.json endings[].rules[]
summary: Threat primitive: checks whether a threat completed all steps.
limit: Threat name matching this arc's threats[].name
consequence: Use with completed; also useful for proactive endings beyond failOutcome
related: fields.arc.endingRule.completed, fields.arc.threat.name

## completed
stage: arcs
scope: arcs/{dir}/arc.json endings[].rules[]
summary: Expected completion state for the threat primitive, default true.
consequence: false can express "threat not yet completed"

## hint
stage: arcs
scope: arcs/{dir}/arc.json endings[].rules[]
summary: Author/model hint explaining when this rule should hold.
consequence: Documentation/context only; not evaluated
