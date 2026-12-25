## name
stage: characters
scope: characters/{dir}/public.json data.cover
summary: 掩护姓名。
consequence: 用于公开伪装称呼，不替代真名

## job
stage: characters
scope: characters/{dir}/public.json data.cover
summary: 掩护职业/身份。
consequence: 仅公开资料

## language
stage: characters
scope: characters/{dir}/public.json data.cover
summary: 掩护身份使用的语言/口音说明。
consequence: 帮助角色扮演语言一致性

## appearance
stage: characters
scope: characters/{dir}/public.json data.cover
summary: 掩护外貌描述。
consequence: 与公开 appearance 不同的伪装细节

## documents
stage: characters
scope: characters/{dir}/public.json data.cover
summary: 掩护证件/文件描述列表。
limit: 字符串数组
consequence: 仅设定资料，不自动生成可查验机制
