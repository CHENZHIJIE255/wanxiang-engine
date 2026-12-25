# extensible

## extra
stage: any
required: false
scope: every model object
summary_zh: 作者扩展区：固定 JSON 键 extra 下的任意对象，引擎不解释内容。
summary_en: Author extension area: arbitrary object under fixed JSON key extra; the engine never interprets its contents.
limit_zh: 必须是 JSON 对象；随草稿文件受 2MB 上限约束
limit_en: Must be a JSON object; subject to the 2MB draft file limit
consequence_zh: 原样保留/序列化，不参与校验规则、运行时机制或提示词；固定位置之外的未知字段仍报 unknown_field 且不进入运行时
consequence_en: Preserved/serialized as-is but never interpreted by validation rules, runtime mechanics or prompts; unknown fields outside this fixed slot still fail unknown_field and never enter runtime
related: rules.unknown_fields, constraints.extra_extension, concepts.author_extra
error: unknown_field
