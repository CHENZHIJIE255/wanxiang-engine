## id
stage: arcs
scope: arcs/{dir}/arc.json clues[]
summary: 线索唯一 ID（建议 cl_ 前缀），全草稿唯一。
consequence: 作为解锁/线索视图的持久 id；重复/非法阻断校验
related: pipeline.clue_unlock, constraints.unique_ids

## nodeId
stage: arcs
scope: arcs/{dir}/arc.json clues[]
summary: 所属节点 ID，必须是同一 arc 内已有节点。
consequence: 玩家到达该节点时此线索解锁；未知/跨 arc 节点阻断校验
related: fields.arc.node.id, pipeline.clue_unlock

## content
stage: arcs
scope: arcs/{dir}/arc.json clues[]
summary: 线索正文（玩家可见、简洁可追溯）。
consequence: 解锁后进入玩家线索/上下文；缺失/超长阻断校验
