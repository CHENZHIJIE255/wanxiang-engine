## type
stage: rules
scope: scenario.json combatActions[].effects[]
summary: 效果类型：DAMAGE、HEAL、ADD_STATUS、REMOVE_STATUS。
limit: 允许值 DAMAGE、HEAL、ADD_STATUS、REMOVE_STATUS
consequence: 按类型读取 target/formula/statusId；非法类型阻断校验
related: fields.combatAction.effects

## target
stage: rules
scope: scenario.json combatActions[].effects[]
summary: 效果作用对象：SELF 或 TARGET。
limit: 允许值 SELF、TARGET；省略时 DAMAGE/ADD_STATUS/REMOVE_STATUS 默认 TARGET，HEAL 默认 SELF
consequence: 决定公式 target.* 变量绑定与效果应用对象；SELF 行动/目标不可绑定他人时使用 target.* 会被拒绝

## formula
stage: rules
scope: scenario.json combatActions[].effects[]
summary: DAMAGE/HEAL 的规则 DSL 数值公式（可含骰子与角色 stats）。
limit: 必填且必须返回 INT/FLOAT；只允许白名单函数
consequence: 在服务端求值并转为整数结算；非法公式/类型阻断校验
related: fields.combatAction.effect.type

## statusId
stage: rules
scope: scenario.json combatActions[].effects[]
summary: ADD_STATUS / REMOVE_STATUS 操作的状态 ID。
consequence: 缺少或空白阻断校验；状态变更由状态机校验并写日志
related: fields.combatAction.effect.type
