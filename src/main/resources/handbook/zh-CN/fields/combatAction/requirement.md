## type
stage: rules
scope: scenario.json combatActions[].requirements[]
summary: 前提类型：HAS_STATUS、LACKS_STATUS、HP_AT_LEAST、HP_AT_MOST、ALL、ANY、NOT。
limit: 允许值 HAS_STATUS、LACKS_STATUS、HP_AT_LEAST、HP_AT_MOST、ALL、ANY、NOT
consequence: 按类型读取 statusId/hp/requirements/requirement；非法类型或缺少必需字段阻断校验
related: fields.combatAction.requirements

## statusId
stage: rules
scope: scenario.json combatActions[].requirements[]
summary: HAS_STATUS / LACKS_STATUS 检查的状态 ID。
consequence: 对应状态存在/不存在时谓词为真；缺少该字段阻断校验

## hp
stage: rules
scope: scenario.json combatActions[].requirements[]
summary: HP_AT_LEAST / HP_AT_MOST 比较的 HP 阈值（非负整数）。
consequence: 当前 HP 大于等于/小于等于该值时谓词为真；缺失或负数阻断校验

## requirements
stage: rules
scope: scenario.json combatActions[].requirements[]
summary: ALL / ANY 组合的子条件列表。
consequence: ALL 要求全部为真，ANY 要求任一为真；空列表阻断校验
related: fields.combatAction.requirement.type

## requirement
stage: rules
scope: scenario.json combatActions[].requirements[]
summary: NOT 取反的单个子条件。
consequence: 子条件为真时取反为假；缺少该字段阻断校验
related: fields.combatAction.requirement.type
