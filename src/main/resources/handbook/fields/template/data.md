# template.data

## transientBase
stage: world_skeleton
required: false
scope: templates/<file>.json data
summary_zh: 是否可作为临时路人/NPC 基类模板；默认 false，可用的路人模板需写 true。
summary_en: Whether this template can serve as a transient passerby/NPC base; default false, authorable transient templates set true.
consequence_zh: 只有 true 的模板会进入临时角色目录供 new_actors 选择；没有 true 模板时 new_actors 只能自动兜底/忽略
consequence_en: Only true templates enter the transient catalog for new_actors; without one, new_actors cannot use a template
related: constraints.template_usage, pipeline.turn

## default
stage: world_skeleton
required: false
scope: templates/<file>.json data
summary_zh: 是否为临时角色默认模板（tags/name 未匹配时的兜底），默认 false。
summary_en: Whether this is the default transient template fallback, default false.
consequence_zh: 多个默认时按 id 排序选择；无匹配时也回退到第一个可用模板
consequence_en: When multiple defaults exist id order picks one; with no match runtime falls back to the first eligible template
related: fields.template.data.transientBase, fields.template.data.tags

## description
stage: world_skeleton
required: false
scope: templates/<file>.json data
summary_zh: 模板简述，展示在临时模板目录中帮助模型选择。
summary_en: Short template description shown in the transient catalog to guide selection.
consequence_zh: 进入目录文本；建议简洁说明身份/场景
consequence_en: Catalog text; keep concise about identity/setting

## summary
stage: world_skeleton
required: false
scope: templates/<file>.json data
summary_zh: 模板摘要（较长说明/背景）。
summary_en: Template summary (longer description/background).
consequence_zh: 作为模板背景资料
consequence_en: Template background reference

## tags
stage: world_skeleton
required: false
scope: templates/<file>.json data
summary_zh: 模板匹配标签列表（地域/职业/文化等），用于按 name/role 文本匹配临时模板。
summary_en: Tags (region/occupation/culture etc.) used to match transient templates from name/role text.
limit_zh: 字符串数组
limit_en: Array of strings
consequence_zh: new_actors 未指定模板时按 name+role 文本与 tags 命中数选择；建议写常用身份/地域词
consequence_en: When new_actors omits template, runtime scores tags against name+role text; use common identity/region words
related: fields.template.data.default

## commonKnowledge
stage: world_skeleton
required: false
scope: templates/<file>.json data
summary_zh: 模板提供的时代/文化/地域常识条目。
summary_en: Common era/culture/region knowledge provided by the template.
limit_zh: 字符串数组，建议 3–5 条
limit_en: Array of strings; 3-5 entries recommended
consequence_zh: 进入角色视角作为常识/知识边界，降低路人出戏；模板 public 常识不要包含秘密
consequence_en: Enters character view as common knowledge/boundaries; keep secrets out
related: constraints.common_knowledge

## worldview
stage: world_skeleton
required: false
scope: templates/<file>.json data
summary_zh: 模板世界观条目列表（文本/确信度/可证伪）。
summary_en: Template worldview entries (text/certainty/falsifiable).
consequence_zh: 作为生成/扮演路人角色的认知背景
consequence_en: Cognitive background for generated/played transient characters
related: fields.template.worldview.text

## values
stage: world_skeleton
required: false
scope: templates/<file>.json data
summary_zh: 自由倾向值表（如 security/family/money/trustOutsiders），仅角色扮演参考，引擎不做计算。
summary_en: Free-form values map (e.g. security/family/money/trustOutsiders) for roleplay reference; no engine calculation.
limit_zh: map<string,any>，key 自由
limit_en: map<string,any>; arbitrary keys
consequence_zh: 随模板进入角色数据，不参与判定
consequence_en: Carried into character data; not used in checks
related: rules.dynamic_maps

## constraints
stage: world_skeleton
required: false
scope: templates/<file>.json data
summary_zh: 模板行为约束/语言边界列表。
summary_en: Template behavior/voice constraints.
limit_zh: 字符串数组
limit_en: Array of strings
consequence_zh: 约束临时角色的说话与行为
consequence_en: Constraints transient character speech/behavior

## speech
stage: world_skeleton
required: false
scope: templates/<file>.json data
summary_zh: 模板说话风格/口吻说明。
summary_en: Template speech style/voice description.
consequence_zh: 进入角色扮演提示词；写清时代用语与禁忌
consequence_en: Injected into roleplay prompts; state era diction and taboos
