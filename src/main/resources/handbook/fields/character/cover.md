# character.cover

## name
stage: characters
required: false
scope: characters/<dir>/public.json data.cover
summary_zh: 掩护姓名。
summary_en: Cover name.
consequence_zh: 用于公开伪装称呼，不替代真名
consequence_en: Used as public cover name; does not replace true name

## job
stage: characters
required: false
scope: characters/<dir>/public.json data.cover
summary_zh: 掩护职业/身份。
summary_en: Cover occupation/identity.
consequence_zh: 仅公开资料
consequence_en: Public profile only

## language
stage: characters
required: false
scope: characters/<dir>/public.json data.cover
summary_zh: 掩护身份使用的语言/口音说明。
summary_en: Cover language/accent description.
consequence_zh: 帮助角色扮演语言一致性
consequence_en: Helps roleplay language consistency

## appearance
stage: characters
required: false
scope: characters/<dir>/public.json data.cover
summary_zh: 掩护外貌描述。
summary_en: Cover appearance description.
consequence_zh: 与公开 appearance 不同的伪装细节
consequence_en: Disguise details distinct from public appearance

## documents
stage: characters
required: false
scope: characters/<dir>/public.json data.cover
summary_zh: 掩护证件/文件描述列表。
summary_en: List of cover documents/details.
limit_zh: 字符串数组
limit_en: Array of strings
consequence_zh: 仅设定资料，不自动生成可查验机制
consequence_en: Narrative reference only; no automatic verification mechanics
