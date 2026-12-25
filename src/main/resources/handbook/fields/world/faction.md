# world.faction

## id
stage: world_skeleton
required: true
scope: world/factions/<id>.json
summary_zh: 派系唯一 ID（建议 f_ 前缀），在地区/派系/角色 Actor ID 空间内唯一。
summary_en: Unique faction id (f_ prefix recommended), unique across region/faction/character actor ids.
limit_zh: 1–16 字符，仅字母/数字/下划线/连字符
limit_en: 1-16 chars; letters/digits/underscore/hyphen
consequence_zh: 作为 memberships.orgId、orgKnowledge.orgId、docs.factions 的引用目标；重复/非法阻断校验
consequence_en: Referenced by memberships.orgId, orgKnowledge.orgId and docs.factions; duplicates/invalid ids block validation
related: constraints.unique_ids, constraints.world_split_files
error: faction_missing_id, duplicate_faction, id_too_long, invalid_id

## name
stage: world_skeleton
required: true
scope: world/factions/<id>.json
summary_zh: 派系显示名，用于图鉴与叙事识别。
summary_en: Faction display name for codex and narration.
limit_zh: 非空，≤64 字符
limit_en: Non-empty, ≤64 chars
consequence_zh: 空/超长阻断校验；重名会造成指代不清
consequence_en: Empty/overlong blocks validation; duplicate names make references ambiguous
error: faction_missing_name, faction_name_too_long

## commonKnowledge
stage: world_skeleton
required: false
scope: world/factions/<id>.json
summary_zh: 派系内部/外界普遍知道的常识条目；建议 3–5 条。
summary_en: Facts insiders or the public know about the faction; 3-5 entries recommended.
limit_zh: 字符串数组
limit_en: Array of strings
consequence_zh: 作为派系公开常识进入上下文与图鉴；为空给 faction_common_knowledge_missing 警告
consequence_en: Enters context/codex as public faction knowledge; empty warns faction_common_knowledge_missing
related: constraints.common_knowledge
error: faction_common_knowledge_missing
