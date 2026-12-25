## id
stage: world_skeleton
scope: templates/{file}.json
summary: Unique template id (t_ prefix recommended), unique across the draft.
consequence: Referenced by character templates or selected for new_actors; missing/duplicate/invalid blocks validation
related: constraints.template_usage

## name
stage: world_skeleton
scope: templates/{file}.json
summary: Template display name.
consequence: Empty/overlong blocks validation; used in template catalog/character views

## data
stage: world_skeleton
scope: templates/{file}.json
summary: Template profile object (transientBase/default/description/tags/commonKnowledge/worldview/values/constraints/speech, etc.).
consequence: Enters template catalog and bound character views; only data.transientBase=true templates are eligible for transient/new-actor generation
related: fields.template.data.transientBase, constraints.template_usage
