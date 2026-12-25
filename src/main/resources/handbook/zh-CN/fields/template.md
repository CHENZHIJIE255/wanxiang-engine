## id
stage: world_skeleton
scope: templates/{file}.json
summary: 模板唯一 ID（建议 t_ 前缀），全草稿唯一。
consequence: 被角色 templates 引用或供 new_actors 选择；缺失/重复/非法阻断校验
related: constraints.template_usage

## name
stage: world_skeleton
scope: templates/{file}.json
summary: 模板显示名。
consequence: 空/超长阻断校验；用于模板目录与角色视图

## data
stage: world_skeleton
scope: templates/{file}.json
summary: 模板资料对象（transientBase/default/description/tags/commonKnowledge/worldview/values/constraints/speech 等）。
consequence: 进入模板目录与绑定角色的视角；template.data.transientBase=true 才会被选作临时路人/新角色基类
related: fields.template.data.transientBase, constraints.template_usage
