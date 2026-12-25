# pipeline

## pipeline.turn
category: pipeline
title_zh: 回合流水线（作者视角）
title_en: Turn pipeline (author view)
summary_zh: 每回合：玩家行动→事实/事件层→在场角色 Agent→叙事→记录与审校→短事务落库；审校失败或输出异常会阻断整回合落库。
summary_en: Each turn: player action → facts/events → on-scene character agents → narration → record/review → short transaction apply; failed review or invalid output blocks the whole turn from persisting.
body_zh: 五阶段含义：1) 事实层 GM 解析行动、时间推进、公开事实与 deltas；2) 在场角色 Agent 只按自己知道的秘密/信念/记忆反应并产出提案/私聊；3) 叙事层生成剧情与选项；4) 记录员输出结构化 delta，审校员检查并修补，重写后二次审校；5) 引擎应用节点推进、威胁/议程、事件、锚点/反应、物品栏、秘密暴露并落库。模型调用在事务外，事务内只应用状态。
body_en: Five stages: 1) facts GM parses action, advances time, emits public facts and deltas; 2) on-scene character agents react only from known secrets/beliefs/memories and emit proposals/messages; 3) narration writes story/options; 4) recorder emits structured deltas and reviewer checks/patches with a second review; 5) engine applies node advance, threats/agendas, events, anchors/reactions, inventory, secret exposure and persists. LLM calls stay outside the transaction; the transaction applies state only.
consequence_zh: 作者设计后果：静态字段决定谁看见什么、何时推进/解锁、谁会因时间或秘密暴露改变；不要把运行时状态当静态字段写
consequence_en: Author consequences: static fields decide who sees what, when things advance/unlock and who changes from time or secret exposure; never write runtime state as static fields
related: pipeline.fact_stage, pipeline.character_stage, pipeline.narrative_stage, pipeline.review_stage, pipeline.apply_stage
audience: editor, author

## pipeline.fact_stage
category: pipeline
title_zh: 事实阶段
title_en: Fact stage
summary_zh: 事实层 GM 读取上下文，解析玩家行动并生成公开 facts、时间推进与 deltas；可使用有限只读工具/查询。
summary_en: The facts-layer GM reads context, interprets player action and emits public facts, time advancement and deltas; it may use limited read-only queries.
consequence_zh: 事实里的 perceived_by/visible 决定角色能否听见/看见；玩家未授权说出的秘密关键词只记未证实 claim，不授予知识
consequence_en: perceived_by/visible in facts control who hears/sees; unauthorized player keywords become unverified claims without granting knowledge
related: pipeline.fact_visibility, secrets.claims, pipeline.locked_facts
audience: editor, author

## pipeline.character_stage
category: pipeline
title_zh: 角色阶段
title_en: Character stage
summary_zh: 只对在场/行动相关的 AI 角色运行角色 Agent；每个角色只看到自己视角的公开事实、已知秘密、信念、记忆和物品。
summary_en: Character agents run only for on-scene/relevant AI characters; each sees public facts, authorized secrets, beliefs, memories and items from their own perspective.
consequence_zh: 角色输出受硬拦截（泄密/未授权秘密/无证据学习）和输出门禁约束；角色可提交关系认知、目标提案、私下交流、议程推进；只能提状态提案，引擎决定是否生效
consequence_en: Character output is hard-gated against leaks, unauthorized secrets and unsupported learning; agents may propose relation updates, goals, private messages and agenda advance; the engine decides whether proposals apply
related: secrets.isolation, pipeline.agenda_offscreen, pipeline.reactions
audience: editor, author

## pipeline.narrative_stage
category: pipeline
title_zh: 叙事阶段
title_en: Narrative stage
summary_zh: 叙事层生成玩家可见剧情与选项；对未解锁世界事实的关键词命中做硬性拦截并重写。
summary_en: The narrative stage writes player-facing story/options and hard-rejects narration/options that hit keywords of still-locked world facts, forcing a rewrite.
consequence_zh: 锁定事实在解锁前不应出现在叙事/选项；反复违规会触发重试/失败，而不是泄漏
consequence_en: Locked facts must not appear in narration/options before unlock; repeated violations trigger retry/failure instead of leaking
related: pipeline.locked_facts, rules.narrative_guard
audience: editor, author

## pipeline.review_stage
category: pipeline
title_zh: 记录与审校阶段
title_en: Record and review stage
summary_zh: 记录员把叙事结果整理为结构化 deltas；审校员检查事实/叙事/状态一致性并修补，必要时重写后二次审校。
summary_en: The recorder turns narration into structured deltas; reviewers check fact/narration/state consistency and patch, with a second review after rewrites.
consequence_zh: 审校失败/空结果会阻断落库（fail-closed）；因此作者字段契约和证据设计应清晰，避免模型反复失败
consequence_en: Review failure/empty output blocks persistence (fail-closed); clear author contracts and evidence design reduce repeated failures
related: rules.evidence_rules, pipeline.apply_stage
audience: editor, author

## pipeline.apply_stage
category: pipeline
title_zh: 状态应用阶段
title_en: State apply stage
summary_zh: 引擎在短事务内应用 deltas：好感/物品/flags/信念/新角色/意图/事件反应/NPC 状态/队伍/位置/支线；随后节点推进、威胁/议程、锚点与定时事件。
summary_en: The engine applies deltas in a short transaction: affinity/items/flags/beliefs/new actors/intents/reactions/NPC status/party/location/side quests; then node advance, threats/agendas, anchors and scheduled events.
consequence_zh: 事件反应在 flags/affinity 之后触发；无证据支持的结局 flag 会被过滤；剧情 flag 应在证据中出现
consequence_en: Event reactions fire after flags/affinity; ending flags without evidence are filtered out; narrative flags should be evidenced in the turn
related: pipeline.ending_resolution, pipeline.threat_progression, pipeline.anchors, rules.evidence_rules
audience: editor, author

## pipeline.fact_visibility
category: pipeline
title_zh: 事实可见性
title_en: Fact visibility
summary_zh: 运行时每条 fact 带 actor、visible（full/partial/...）、perceived_by 等；可见性决定谁能听见/看见以及秘密暴露的 heardBy。
summary_en: Each runtime fact carries actor, visible (full/partial/...) and perceived_by; visibility determines who hears/sees and exposure heardBy.
consequence_zh: 作者设计秘密/秘密场景时，要让“在场且能感知”的角色出现在 perceived_by，否则秘密不会传播；partial 事实只暴露 player_sees
consequence_en: For secret scenes, include everyone present and able to perceive in perceived_by or exposure won't propagate; partial facts expose only player_sees
related: secrets.exposure, secrets.authorization, pipeline.fact_stage
audience: editor, author

## pipeline.locked_facts
category: pipeline
title_zh: 锁定事实
title_en: Locked facts
summary_zh: world.facts 的 lockedUntil 指向某节点；当前激活 arc 的节点进度未到达该节点前，该事实保持锁定。
summary_en: A world fact with lockedUntil pointing at a node stays locked until the active arc's node progression reaches that node.
consequence_zh: 解锁前：fact 仍供 GM 作为“未解锁事实”参考，但叙事/选项若命中其 keywords（无 keywords 时用全文）会被硬拦截重写；解锁后正常进入上下文
consequence_en: Before unlock the fact is listed to the GM as locked, but narration/options hitting its keywords (or full text if no keywords) are hard-rejected and rewritten; after unlock it enters context normally
related: fields.world.fact.lockedUntil, fields.world.fact.keywords, rules.narrative_guard, pipeline.node_advance
audience: editor, author

## pipeline.node_advance
category: pipeline
title_zh: 节点推进
title_en: Node advancement
summary_zh: 当前激活支线按 nodes 的 ord 推进；满足 advanceAnyFlags、advanceOnLocation、advanceAnyKeywords 之一，或模型写 advance=true 时进入下一节点。
summary_en: The active arc advances nodes by ord when any of advanceAnyFlags, advanceOnLocation or advanceAnyKeywords matches, or the model sets advance=true.
consequence_zh: advanceAnyFlags 查存档 flags；advanceOnLocation 用当前地点文本/地区层级匹配；advanceAnyKeywords 在本回合证据文本中匹配并排除同一分句否定用法；多个条件为 OR
consequence_en: advanceAnyFlags checks save flags; advanceOnLocation matches location text/region hierarchy; advanceAnyKeywords matches turn evidence and skips negated same-clause occurrences; conditions OR together
related: fields.arc.node.advanceAnyFlags, fields.arc.node.advanceOnLocation, fields.arc.node.advanceAnyKeywords, pipeline.ending_resolution
audience: editor, author

## pipeline.ending_resolution
category: pipeline
title_zh: 结局推导
title_en: Ending resolution
summary_zh: 每回合状态应用后按 endings 数组顺序检查规则，首个匹配的结局生效并把 active arc 标记为 DONE；没有匹配则游戏继续。
summary_en: After state apply each turn, ending rules are evaluated in list order; the first matching ending wins and marks the active arc DONE; otherwise play continues.
consequence_zh: 规则原语：flag（可带 equals 与 evidence 约束）、npc（in 状态列表）、threat（completed）；match=all 默认，any 任一即可；威胁推进完成时也会直接写入 failOutcome 结局
consequence_en: Rule primitives: flag (optional equals/evidence), npc (in status list), threat (completed); match=all by default, any for any rule; threat completion also writes failOutcome directly
related: fields.arc.ending.rules, rules.ending_rules, pipeline.threat_progression
audience: editor, author

## pipeline.threat_progression
category: pipeline
title_zh: 威胁推进
title_en: Threat progression
summary_zh: 威胁按游戏时间流逝自动前进：每累计 hoursPerStep 小时前进一步；走完所有 steps 时触发 failOutcome 并把 arc 置 DONE。
summary_en: Threats advance automatically with game time: one step per accumulated hoursPerStep; completing all steps triggers failOutcome and marks the arc DONE.
consequence_zh: 威胁对应角色名处于 captured/dead 时冻结；left 不冻结；每个非最终步骤会生成世界事件/提醒
consequence_en: Freezes when the matching character name is captured/dead; left does not freeze; each non-final step creates a world event/notice
related: fields.arc.threat.hoursPerStep, fields.arc.threat.failOutcome, fields.arc.threat.places
audience: editor, author

## pipeline.agenda_offscreen
category: pipeline
title_zh: 幕后议程
title_en: Off-screen agenda
summary_zh: 每个 AI 角色可按 secret.data.agenda 在不在场时按 hoursPerStep 自动推进步骤，生成只属于该角色的幕后事件与记忆。
summary_en: Each AI character may advance secret.data.agenda steps over time while off-screen by hoursPerStep, creating character-only off-screen events and memories.
consequence_zh: 在场/与主角互动时暂停自动推进（角色 Agent 可主动推进 1 步）；captured/dead 冻结，left 仍推进；PLAYER 主角的 agenda 休眠，被替换为 AI 后生效
consequence_en: Pauses auto-advance while on-scene/engaged (agent may advance one step); captured/dead freeze, left continues; PLAYER agenda is dormant and activates if replaced by AI
related: fields.character.agenda.steps, fields.character.agenda.hoursPerStep, constraints.agenda_structure
audience: editor, author

## pipeline.anchors
category: pipeline
title_zh: 时间锚点
title_en: Timed anchors
summary_zh: world.anchors 是作者固定的定时事件：运行时钟到达 day/hour/minute 时只触发一次，写入事件并应用 effects，再注入后续事实上下文提醒。
summary_en: world.anchors are authored timed events: fire once when the runtime clock reaches day/hour/minute, record an event, apply effects and inject a context notice.
consequence_zh: visible 默认 true；visible=false 不推给玩家且移除主角目击；witnessedBy 决定目击记录；missEffect/notice 只是 GM 提示；effects 立即自动应用；运行时一次性事件用 deltas.scheduled_events，绝不写进静态文件
consequence_en: visible defaults true; false hides from player and removes protagonist witness; witnessedBy drives witness records; missEffect/notice are GM hints; effects apply immediately; runtime one-off events use deltas.scheduled_events, never static files
related: fields.world.anchor.effects, fields.world.anchor.visible, fields.world.anchor.witnessedBy, constraints.anchors_structure
audience: editor, author

## pipeline.reactions
category: pipeline
title_zh: 事件反应
title_en: Event reactions
summary_zh: world.reactions 在本回合 newEvents 的 summary 文本/flags 满足 when 条件时由引擎应用 effects；默认 once=true 只触发一次。
summary_en: world.reactions apply effects when this turn's newEvents summaries/flags satisfy when; once=true by default fires only once.
consequence_zh: 匹配来源是本回合 newEvents 摘要而不是整段叙事；once 触发后记入 eventReactionsFired；notice 只进入内部 GM 提醒；effects 支持 flags/facts/affinity/intents/items
consequence_en: Matching uses this turn's newEvents summaries, not full narration; fired once-rules are recorded in eventReactionsFired; notice is internal GM only; effects support flags/facts/affinity/intents/items
related: fields.world.reaction.when, fields.world.reaction.effects, fields.world.reaction.once, constraints.reaction_structure
audience: editor, author

## pipeline.clue_unlock
category: pipeline
title_zh: 线索解锁
title_en: Clue unlock
summary_zh: 线索绑定到同 arc 节点；玩家到达该节点（nodeOrd 索引到该节点）时线索自动解锁并进入玩家线索/上下文。
summary_en: Clues bind to a node in the same arc; when the player reaches that node, the clue unlocks into player clues/context.
consequence_zh: 线索内容必须玩家可见且简洁；节点没有推进条件时给 clue_node_unreachable_hint 警告
consequence_en: Clue content must be player-visible and concise; clues on nodes without advance conditions warn clue_node_unreachable_hint
related: fields.arc.clue.nodeId, fields.arc.clue.content, fields.arc.node.advanceAnyKeywords
audience: editor, author

## pipeline.items_inventory
category: pipeline
title_zh: 物品与物品栏
title_en: Items and inventory
summary_zh: 只有主角拥有运行时物品栏；主角 secret.items 是新开局/重置的初始物品；其他角色物品仅静态资料。
summary_en: Only the protagonist has runtime inventory; protagonist secret.items seed initial inventory on new game/reset; other characters' items are static reference.
consequence_zh: 运行时 deltas.items/效果 items 按物品名堆叠增减，只影响主角；NPC 交接/交易由叙事表达；worldItem 关联 docs.items 供图鉴显示；count<=0 主角初始物品忽略，扣到 <=0 移除堆叠
consequence_en: Runtime deltas.items/effect items adjust/stack by item name for the protagonist only; NPC handoffs are narrative; worldItem links docs.items for codex; count<=0 protagonist items are skipped at start and stacks are removed at <=0
related: fields.character.secretData.items, fields.character.item.count, fields.world.itemEffect.name, rules.items_inventory
audience: editor, author

## pipeline.membership_knowledge
category: pipeline
title_zh: 组织知识
title_en: Organization knowledge
summary_zh: 角色的 memberships.clearance 与 orgKnowledge.minClearance 联合决定角色能看到哪些组织掌握的 world fact 文本。
summary_en: A character's memberships.clearance compared with orgKnowledge.minClearance decides which faction-held world fact texts appear in their org knowledge.
consequence_zh: 角色在多个派系时取并集；未达标的事实完全不出现；memo 成员引用不存在的角色/派系会阻断校验
consequence_en: Multiple memberships union their visible knowledge; below-clearance facts never appear; unknown actor/faction ids block validation
related: fields.world.membership.clearance, fields.world.orgKnowledge.minClearance, constraints.membership_knowledge
audience: editor, author
