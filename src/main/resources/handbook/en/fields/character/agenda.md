## title
stage: characters
scope: characters/{dir}/secret.json data.agenda
summary: Long-term off-screen goal title.
consequence: Shown in the character's agenda/self view; summarizes the theme

## hoursPerStep
stage: characters
scope: characters/{dir}/secret.json data.agenda
summary: Game hours per agenda step; defaults to 2 hours/step at runtime when omitted.
limit: Must be >0 when present
consequence: Off-screen characters advance by elapsed game time; <=0 blocks validation; too large keeps them static
related: fields.character.agenda.steps, pipeline.agenda_offscreen

## steps
stage: characters
scope: characters/{dir}/secret.json data.agenda
summary: Agenda steps (2-5 recommended); empty triggers character_agenda_missing warning.
limit: Array of strings or {summary, detail} objects; advanced in order at runtime
consequence: Advances off-screen by hoursPerStep creating character-only off-screen events/memories; pauses while engaged (an agent may advance one step); PLAYER agenda is dormant
related: pipeline.agenda_offscreen, constraints.agenda_structure
