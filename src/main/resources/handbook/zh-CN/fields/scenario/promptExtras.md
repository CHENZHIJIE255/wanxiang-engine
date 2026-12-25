## facts
stage: world_docs
scope: scenario.json promptExtras
summary: 可选 事实层 专属提示词文件的相对路径。
limit: 相对路径必须存在且留在草稿根目录内；文本文件 ≤1MB
consequence: 运行时追加到事实层提示词末尾的 scenario_extras priority="lower" 区，不能覆盖引擎硬规则；路径缺失/越界/超长阻断校验
related: rules.prompt_extras, constraints.prompt_extras_structure, concepts.static_runtime

## character_agent
stage: world_docs
scope: scenario.json promptExtras
summary: 可选 角色 Agent 阶段 专属提示词文件的相对路径。
limit: 相对路径必须存在且留在草稿根目录内；文本文件 ≤1MB
consequence: 运行时追加到角色 Agent 阶段提示词末尾的 scenario_extras priority="lower" 区，不能覆盖引擎硬规则；路径缺失/越界/超长阻断校验
related: rules.prompt_extras, constraints.prompt_extras_structure, concepts.static_runtime

## narrative
stage: world_docs
scope: scenario.json promptExtras
summary: 可选 叙事层 专属提示词文件的相对路径。
limit: 相对路径必须存在且留在草稿根目录内；文本文件 ≤1MB
consequence: 运行时追加到叙事层提示词末尾的 scenario_extras priority="lower" 区，不能覆盖引擎硬规则；路径缺失/越界/超长阻断校验
related: rules.prompt_extras, constraints.prompt_extras_structure, concepts.static_runtime

## state
stage: world_docs
scope: scenario.json promptExtras
summary: 可选 状态记录/记录员阶段 专属提示词文件的相对路径。
limit: 相对路径必须存在且留在草稿根目录内；文本文件 ≤1MB
consequence: 运行时追加到状态记录/记录员阶段提示词末尾的 scenario_extras priority="lower" 区，不能覆盖引擎硬规则；路径缺失/越界/超长阻断校验
related: rules.prompt_extras, constraints.prompt_extras_structure, concepts.static_runtime

## review
stage: world_docs
scope: scenario.json promptExtras
summary: 可选 审校阶段 专属提示词文件的相对路径。
limit: 相对路径必须存在且留在草稿根目录内；文本文件 ≤1MB
consequence: 运行时追加到审校阶段提示词末尾的 scenario_extras priority="lower" 区，不能覆盖引擎硬规则；路径缺失/越界/超长阻断校验
related: rules.prompt_extras, constraints.prompt_extras_structure, concepts.static_runtime

## summarize
stage: world_docs
scope: scenario.json promptExtras
summary: 可选 前情提要 专属提示词文件的相对路径。
limit: 相对路径必须存在且留在草稿根目录内；文本文件 ≤1MB
consequence: 运行时追加到前情提要提示词末尾的 scenario_extras priority="lower" 区，不能覆盖引擎硬规则；路径缺失/越界/超长阻断校验
related: rules.prompt_extras, constraints.prompt_extras_structure, concepts.static_runtime
