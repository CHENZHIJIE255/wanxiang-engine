## id
stage: world_skeleton
scope: world/factions/{id}.json
summary: 派系唯一 ID（建议 f_ 前缀），在地区/派系/角色 Actor ID 空间内唯一。
consequence: 作为 memberships.orgId、orgKnowledge.orgId、docs.factions 的引用目标；重复/非法阻断校验
related: constraints.unique_ids, constraints.world_split_files

## name
stage: world_skeleton
scope: world/factions/{id}.json
summary: 派系显示名，用于图鉴与叙事识别。
consequence: 空/超长阻断校验；重名会造成指代不清

## commonKnowledge
stage: world_skeleton
scope: world/factions/{id}.json
summary: 派系内部/外界普遍知道的常识条目；建议 3–5 条。
limit: 字符串数组
consequence: 作为派系公开常识进入上下文与图鉴；为空给 faction_common_knowledge_missing 警告
related: constraints.common_knowledge
