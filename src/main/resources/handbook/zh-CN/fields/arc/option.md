## kind
stage: arcs
scope: arcs/{dir}/arc.json nodes[].options[]
summary: 选项类型：talk / investigate / push / risk，默认 talk。
consequence: 用于分类玩家意图/展示；其他值阻断校验；不作为硬性行动限制

## text
stage: arcs
scope: arcs/{dir}/arc.json nodes[].options[]
summary: 选项显示文本（玩家可选择的行动描述）。
limit: 非空
consequence: 为空阻断校验；应具体可执行而非泛泛“继续”
