## extra
stage: any
scope: every model object
summary: Author extension area: arbitrary object under fixed JSON key extra; the engine never interprets its contents.
limit: Must be a JSON object; subject to the 2MB draft file limit
consequence: Preserved/serialized as-is but never interpreted by validation rules, runtime mechanics or prompts; unknown fields outside this fixed slot still fail unknown_field and never enter runtime
related: rules.unknown_fields, constraints.extra_extension, concepts.author_extra
