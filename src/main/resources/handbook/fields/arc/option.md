# arc.option

## kind
stage: arcs
required: false
scope: arcs/<dir>/arc.json nodes[].options[]
summary_zh: 选项类型：talk / investigate / push / risk，默认 talk。
summary_en: Option kind: talk / investigate / push / risk, default talk.
limit_zh: talk、investigate、push、risk 之一
limit_en: One of talk, investigate, push, risk
consequence_zh: 用于分类玩家意图/展示；其他值阻断校验；不作为硬性行动限制
consequence_en: Classifies player intent/display; other values block validation; not a hard action restriction
error: option_invalid_kind

## text
stage: arcs
required: true
scope: arcs/<dir>/arc.json nodes[].options[]
summary_zh: 选项显示文本（玩家可选择的行动描述）。
summary_en: Option display text (an action the player may choose).
limit_zh: 非空
limit_en: Non-empty
consequence_zh: 为空阻断校验；应具体可执行而非泛泛“继续”
consequence_en: Empty blocks validation; make it concrete rather than generic continue
error: option_missing_text
