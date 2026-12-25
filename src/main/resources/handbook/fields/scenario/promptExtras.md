# scenario.promptExtras

## facts
stage: world_docs
required: false
scope: scenario.json promptExtras
summary_zh: 可选 事实层 专属提示词文件的相对路径。
summary_en: Optional relative path to a prompt-extension file for the facts layer.
limit_zh: 相对路径必须存在且留在草稿根目录内；文本文件 ≤1MB
limit_en: Relative path must exist inside the draft root; text file ≤1MB
consequence_zh: 运行时追加到事实层提示词末尾的 <scenario_extras priority="lower"> 区，不能覆盖引擎硬规则；路径缺失/越界/超长阻断校验
consequence_en: Appended at runtime inside <scenario_extras priority="lower"> after the facts layer prompt; cannot override hard rules; missing/escaping/oversized files block validation
related: rules.prompt_extras, constraints.prompt_extras_structure, concepts.static_runtime
error: missing_file, path_escape, file_too_large

## character_agent
stage: world_docs
required: false
scope: scenario.json promptExtras
summary_zh: 可选 角色 Agent 阶段 专属提示词文件的相对路径。
summary_en: Optional relative path to a prompt-extension file for the character agent stage.
limit_zh: 相对路径必须存在且留在草稿根目录内；文本文件 ≤1MB
limit_en: Relative path must exist inside the draft root; text file ≤1MB
consequence_zh: 运行时追加到角色 Agent 阶段提示词末尾的 <scenario_extras priority="lower"> 区，不能覆盖引擎硬规则；路径缺失/越界/超长阻断校验
consequence_en: Appended at runtime inside <scenario_extras priority="lower"> after the character agent stage prompt; cannot override hard rules; missing/escaping/oversized files block validation
related: rules.prompt_extras, constraints.prompt_extras_structure, concepts.static_runtime
error: missing_file, path_escape, file_too_large

## narrative
stage: world_docs
required: false
scope: scenario.json promptExtras
summary_zh: 可选 叙事层 专属提示词文件的相对路径。
summary_en: Optional relative path to a prompt-extension file for the narrative stage.
limit_zh: 相对路径必须存在且留在草稿根目录内；文本文件 ≤1MB
limit_en: Relative path must exist inside the draft root; text file ≤1MB
consequence_zh: 运行时追加到叙事层提示词末尾的 <scenario_extras priority="lower"> 区，不能覆盖引擎硬规则；路径缺失/越界/超长阻断校验
consequence_en: Appended at runtime inside <scenario_extras priority="lower"> after the narrative stage prompt; cannot override hard rules; missing/escaping/oversized files block validation
related: rules.prompt_extras, constraints.prompt_extras_structure, concepts.static_runtime
error: missing_file, path_escape, file_too_large

## state
stage: world_docs
required: false
scope: scenario.json promptExtras
summary_zh: 可选 状态记录/记录员阶段 专属提示词文件的相对路径。
summary_en: Optional relative path to a prompt-extension file for the state record stage.
limit_zh: 相对路径必须存在且留在草稿根目录内；文本文件 ≤1MB
limit_en: Relative path must exist inside the draft root; text file ≤1MB
consequence_zh: 运行时追加到状态记录/记录员阶段提示词末尾的 <scenario_extras priority="lower"> 区，不能覆盖引擎硬规则；路径缺失/越界/超长阻断校验
consequence_en: Appended at runtime inside <scenario_extras priority="lower"> after the state record stage prompt; cannot override hard rules; missing/escaping/oversized files block validation
related: rules.prompt_extras, constraints.prompt_extras_structure, concepts.static_runtime
error: missing_file, path_escape, file_too_large

## review
stage: world_docs
required: false
scope: scenario.json promptExtras
summary_zh: 可选 审校阶段 专属提示词文件的相对路径。
summary_en: Optional relative path to a prompt-extension file for the review stage.
limit_zh: 相对路径必须存在且留在草稿根目录内；文本文件 ≤1MB
limit_en: Relative path must exist inside the draft root; text file ≤1MB
consequence_zh: 运行时追加到审校阶段提示词末尾的 <scenario_extras priority="lower"> 区，不能覆盖引擎硬规则；路径缺失/越界/超长阻断校验
consequence_en: Appended at runtime inside <scenario_extras priority="lower"> after the review stage prompt; cannot override hard rules; missing/escaping/oversized files block validation
related: rules.prompt_extras, constraints.prompt_extras_structure, concepts.static_runtime
error: missing_file, path_escape, file_too_large

## summarize
stage: world_docs
required: false
scope: scenario.json promptExtras
summary_zh: 可选 前情提要 专属提示词文件的相对路径。
summary_en: Optional relative path to a prompt-extension file for the summary stage.
limit_zh: 相对路径必须存在且留在草稿根目录内；文本文件 ≤1MB
limit_en: Relative path must exist inside the draft root; text file ≤1MB
consequence_zh: 运行时追加到前情提要提示词末尾的 <scenario_extras priority="lower"> 区，不能覆盖引擎硬规则；路径缺失/越界/超长阻断校验
consequence_en: Appended at runtime inside <scenario_extras priority="lower"> after the summary stage prompt; cannot override hard rules; missing/escaping/oversized files block validation
related: rules.prompt_extras, constraints.prompt_extras_structure, concepts.static_runtime
error: missing_file, path_escape, file_too_large
