## id
stage: rules
scope: scenario.json combatActions[]
summary: 战斗行动 ID，用于 actionId 提交与日志记录。
limit: 1–16 字符，仅字母/数字/下划线/连字符；全剧本唯一
consequence: 缺失/非法/重复阻断校验；可与内置动作同名以覆盖默认定义
related: fields.scenario.combatActions

## name
stage: rules
scope: scenario.json combatActions[]
summary: 行动显示名称；省略时使用 id。
consequence: 用于战斗面板与日志展示，不参与规则计算

## targetMode
stage: rules
scope: scenario.json combatActions[]
summary: 行动目标模式：SELF（自身）、SINGLE_OPPONENT（单体敌人）或 ALL_OPPONENTS（全部活跃敌人）。
limit: 允许值 SELF、SINGLE_OPPONENT、ALL_OPPONENTS；省略默认 SELF
consequence: 决定合法目标枚举方式与 target.* 公式变量是否可用；非法值阻断校验
related: fields.combatAction.condition

## requirements
stage: rules
scope: scenario.json combatActions[]
summary: 行动可用前提列表；全部满足后该行动才会出现在合法动作中。
consequence: 不满足时行动不可选；提交时引擎仍会二次硬校验
related: fields.combatAction.requirement.type

## condition
stage: rules
scope: scenario.json combatActions[]
summary: 可选规则 DSL 布尔条件；对候选目标求值，返回 BOOL 才合法。
limit: 禁止骰子与未注册函数；只允许白名单函数与战斗变量
consequence: 编译/类型错误或条件失败阻断校验/行动；条件必须返回 BOOL
related: fields.combatAction.targetMode

## check
stage: rules
scope: scenario.json combatActions[]
summary: 可选检定配置（属性、骰子公式、DC、修正与原因）。
consequence: 行动时由服务端 DiceRoller 掷骰并写入 checkLog；失败仍消耗回合
related: fields.combatAction.check.formula

## effects
stage: rules
scope: scenario.json combatActions[]
summary: 检定成功（或无检定时）应用的效果列表。
consequence: 效果由战斗状态机按顺序校验并应用，伤害/治疗公式由服务端求值
related: fields.combatAction.effect.type
