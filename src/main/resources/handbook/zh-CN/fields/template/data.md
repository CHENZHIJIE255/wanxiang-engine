## transientBase
stage: world_skeleton
scope: templates/{file}.json data
summary: 是否可作为临时路人/NPC 基类模板；默认 false，可用的路人模板需写 true。
consequence: 只有 true 的模板会进入临时角色目录供 new_actors 选择；没有 true 模板时 new_actors 只能自动兜底/忽略
related: constraints.template_usage, pipeline.turn

## default
stage: world_skeleton
scope: templates/{file}.json data
summary: 是否为临时角色默认模板（tags/name 未匹配时的兜底），默认 false。
consequence: 多个默认时按 id 排序选择；无匹配时也回退到第一个可用模板
related: fields.template.data.transientBase, fields.template.data.tags

## description
stage: world_skeleton
scope: templates/{file}.json data
summary: 模板简述，展示在临时模板目录中帮助模型选择。
consequence: 进入目录文本；建议简洁说明身份/场景

## summary
stage: world_skeleton
scope: templates/{file}.json data
summary: 模板摘要（较长说明/背景）。
consequence: 作为模板背景资料

## tags
stage: world_skeleton
scope: templates/{file}.json data
summary: 模板匹配标签列表（地域/职业/文化等），用于按 name/role 文本匹配临时模板。
limit: 字符串数组
consequence: new_actors 未指定模板时按 name+role 文本与 tags 命中数选择；建议写常用身份/地域词
related: fields.template.data.default

## commonKnowledge
stage: world_skeleton
scope: templates/{file}.json data
summary: 模板提供的时代/文化/地域常识条目。
limit: 字符串数组，建议 3–5 条
consequence: 进入角色视角作为常识/知识边界，降低路人出戏；模板 public 常识不要包含秘密
related: constraints.common_knowledge

## worldview
stage: world_skeleton
scope: templates/{file}.json data
summary: 模板世界观条目列表（文本/确信度/可证伪）。
consequence: 作为生成/扮演路人角色的认知背景
related: fields.template.worldview.text

## values
stage: world_skeleton
scope: templates/{file}.json data
summary: 自由倾向值表（如 security/family/money/trustOutsiders），仅角色扮演参考，引擎不做计算。
limit: map(string, any)，key 自由
consequence: 随模板进入角色数据，不参与判定
related: rules.dynamic_maps

## constraints
stage: world_skeleton
scope: templates/{file}.json data
summary: 模板行为约束/语言边界列表。
limit: 字符串数组
consequence: 约束临时角色的说话与行为

## speech
stage: world_skeleton
scope: templates/{file}.json data
summary: 模板说话风格/口吻说明。
consequence: 进入角色扮演提示词；写清时代用语与禁忌
