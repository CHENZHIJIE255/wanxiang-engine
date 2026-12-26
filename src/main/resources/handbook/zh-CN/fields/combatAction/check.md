## attribute
stage: rules
scope: scenario.json combatActions[].check
summary: 检定属性名（如 attack）；写入 checkLog。
limit: 非空字符串
consequence: 缺失阻断校验；仅用于日志与记录，不自动读取角色 stats

## formula
stage: rules
scope: scenario.json combatActions[].check
summary: 检定骰子公式（NdM±K，如 1d20 或 1d20+2）。
limit: 非空；骰子数量/面数/修正受 DiceExpression 上限限制
consequence: 公式非法阻断校验；服务端 DiceRoller 掷骰并执行检定
related: fields.combatAction.check.dc

## dc
stage: rules
scope: scenario.json combatActions[].check
summary: 检定难度 DC，默认 10。
consequence: 结果 total >= dc 判定成功；负值阻断校验
related: fields.combatAction.check.formula

## modifier
stage: rules
scope: scenario.json combatActions[].check
summary: 检定固定修正，默认 0。
limit: 受 DiceExpression 修正范围限制
consequence: 加到检定总和中；超出范围阻断校验

## reason
stage: rules
scope: scenario.json combatActions[].check
summary: 可选的检定原因文本，写入 CheckResult/日志。
consequence: 仅用于展示与审计
