## id
stage: world_skeleton
scope: world/regions/{id}.json
summary: 地区唯一 ID（建议 r_ 前缀），在地区/派系/角色 Actor ID 空间内唯一。
consequence: 作为 entry.location、docs.regions、character.data.regionId 与 parentId 引用目标；重复/非法阻断校验
related: fields.world.region.parentId, constraints.unique_ids, constraints.world_split_files

## name
stage: world_skeleton
scope: world/regions/{id}.json
summary: 地区显示名；运行时用于位置文本匹配与层级图鉴显示。
consequence: 运行时按名称最长/最深匹配当前位置；空/超长阻断校验；避免与其它地区名称重叠
related: constraints.region_hierarchy

## parentId
stage: world_skeleton
scope: world/regions/{id}.json
summary: 可选上级地区 ID，用于构造 国家→城市→区 层级。
limit: 必须指向另一已有地区，不得指向自己或成环
consequence: 命中子地区时同时把上级地区 lore 加入上下文并在图鉴记录祖先地区；非法父级/环阻断校验
related: fields.scenario.entry.location, constraints.region_hierarchy

## currency
stage: world_skeleton
scope: world/regions/{id}.json
summary: 可选当地通用货币名称，仅作叙事与地区图鉴提示，不做汇率或钱包结算。
consequence: 只提供背景提示；实际货币仍是普通可堆叠物品，名称需与物品一致
related: rules.currency_items

## commonKnowledge
stage: world_skeleton
scope: world/regions/{id}.json
summary: 当地居民熟知的常识条目（习俗、物价、规矩、传闻、地理、危险）；建议 3–5 条。
limit: 字符串数组
consequence: 运行时注入当地上下文和地区图鉴，公开给玩家与角色；为空给 region_common_knowledge_missing 警告
related: constraints.common_knowledge
