# template

## id
stage: world_skeleton
required: true
scope: templates/<file>.json
summary_zh: 模板唯一 ID（建议 t_ 前缀），全草稿唯一。
summary_en: Unique template id (t_ prefix recommended), unique across the draft.
limit_zh: 1–16 字符，仅字母/数字/下划线/连字符
limit_en: 1-16 chars; letters/digits/underscore/hyphen
consequence_zh: 被角色 templates 引用或供 new_actors 选择；缺失/重复/非法阻断校验
consequence_en: Referenced by character templates or selected for new_actors; missing/duplicate/invalid blocks validation
related: constraints.template_usage
error: template_missing_id, id_too_long, invalid_id

## name
stage: world_skeleton
required: true
scope: templates/<file>.json
summary_zh: 模板显示名。
summary_en: Template display name.
limit_zh: 非空，≤64 字符
limit_en: Non-empty, ≤64 chars
consequence_zh: 空/超长阻断校验；用于模板目录与角色视图
consequence_en: Empty/overlong blocks validation; used in template catalog/character views
error: template_missing_name, template_name_too_long

## data
stage: world_skeleton
required: false
scope: templates/<file>.json
summary_zh: 模板资料对象（transientBase/default/description/tags/commonKnowledge/worldview/values/constraints/speech 等）。
summary_en: Template profile object (transientBase/default/description/tags/commonKnowledge/worldview/values/constraints/speech, etc.).
consequence_zh: 进入模板目录与绑定角色的视角；template.data.transientBase=true 才会被选作临时路人/新角色基类
consequence_en: Enters template catalog and bound character views; only data.transientBase=true templates are eligible for transient/new-actor generation
related: fields.template.data.transientBase, constraints.template_usage
