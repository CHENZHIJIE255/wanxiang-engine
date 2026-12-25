## transientBase
stage: world_skeleton
scope: templates/{file}.json data
summary: Whether this template can serve as a transient passerby/NPC base; default false, authorable transient templates set true.
consequence: Only true templates enter the transient catalog for new_actors; without one, new_actors cannot use a template
related: constraints.template_usage, pipeline.turn

## default
stage: world_skeleton
scope: templates/{file}.json data
summary: Whether this is the default transient template fallback, default false.
consequence: When multiple defaults exist id order picks one; with no match runtime falls back to the first eligible template
related: fields.template.data.transientBase, fields.template.data.tags

## description
stage: world_skeleton
scope: templates/{file}.json data
summary: Short template description shown in the transient catalog to guide selection.
consequence: Catalog text; keep concise about identity/setting

## summary
stage: world_skeleton
scope: templates/{file}.json data
summary: Template summary (longer description/background).
consequence: Template background reference

## tags
stage: world_skeleton
scope: templates/{file}.json data
summary: Tags (region/occupation/culture etc.) used to match transient templates from name/role text.
limit: Array of strings
consequence: When new_actors omits template, runtime scores tags against name+role text; use common identity/region words
related: fields.template.data.default

## commonKnowledge
stage: world_skeleton
scope: templates/{file}.json data
summary: Common era/culture/region knowledge provided by the template.
limit: Array of strings; 3-5 entries recommended
consequence: Enters character view as common knowledge/boundaries; keep secrets out
related: constraints.common_knowledge

## worldview
stage: world_skeleton
scope: templates/{file}.json data
summary: Template worldview entries (text/certainty/falsifiable).
consequence: Cognitive background for generated/played transient characters
related: fields.template.worldview.text

## values
stage: world_skeleton
scope: templates/{file}.json data
summary: Free-form values map (e.g. security/family/money/trustOutsiders) for roleplay reference; no engine calculation.
limit: map(string, any); arbitrary keys
consequence: Carried into character data; not used in checks
related: rules.dynamic_maps

## constraints
stage: world_skeleton
scope: templates/{file}.json data
summary: Template behavior/voice constraints.
limit: Array of strings
consequence: Constraints transient character speech/behavior

## speech
stage: world_skeleton
scope: templates/{file}.json data
summary: Template speech style/voice description.
consequence: Injected into roleplay prompts; state era diction and taboos
