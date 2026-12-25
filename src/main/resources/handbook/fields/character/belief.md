# character.belief

## text
stage: characters
required: false
scope: characters/<dir>/secret.json beliefs[]
summary_zh: 信念内容（角色认为/相信的事情）。
summary_en: Belief content (what the character thinks/believes).
limit_zh: 非空
limit_en: Non-empty
consequence_zh: 进入角色视角作为认知边界；运行时 belief_updates 可修改
consequence_en: Enters character view as a knowledge boundary; runtime belief_updates may change it
related: fields.character.secret.beliefs

## layer
stage: characters
required: false
scope: characters/<dir>/secret.json beliefs[]
summary_zh: 信念层次：CORE_WORLDVIEW / CURRENT / COMMON，默认 CURRENT。
summary_en: Belief layer: CORE_WORLDVIEW / CURRENT / COMMON, default CURRENT.
limit_zh: 只能是 CORE_WORLDVIEW、CURRENT、COMMON
limit_en: Only CORE_WORLDVIEW, CURRENT, COMMON
consequence_zh: 影响角色对事件的解释框架；非法值阻断校验
consequence_en: Frames how the character interprets events; invalid values block validation
error: invalid_belief_layer

## certainty
stage: characters
required: false
scope: characters/<dir>/secret.json beliefs[]
summary_zh: 对信念的确信度（0–1），默认 0.7。
summary_en: Confidence in the belief (0-1), default 0.7.
limit_zh: 0–1
limit_en: 0-1
consequence_zh: 超出范围阻断校验；影响角色扮演中坚持/动摇程度
consequence_en: Out-of-range blocks validation; informs how strongly roleplay holds or questions it
error: invalid_belief_certainty

## truthValue
stage: characters
required: false
scope: characters/<dir>/secret.json beliefs[]
summary_zh: 客观真值：TRUE / FALSE / UNKNOWN，默认 UNKNOWN。
summary_en: Objective truth: TRUE / FALSE / UNKNOWN, default UNKNOWN.
limit_zh: 只能是 TRUE、FALSE、UNKNOWN
limit_en: Only TRUE, FALSE, UNKNOWN
consequence_zh: 区分角色误信与事实；非法值阻断校验
consequence_en: Separates mistaken beliefs from facts; invalid values block validation
error: invalid_belief_truth

## source
stage: characters
required: false
scope: characters/<dir>/secret.json beliefs[]
summary_zh: 信念来源说明（谁说的/哪里看到的）。
summary_en: Where the belief came from (who said it / where seen).
consequence_zh: 作为角色资料/扮演线索，不自动建立事实
consequence_en: Roleplay reference; does not create facts automatically

## falsifiable
stage: characters
required: false
scope: characters/<dir>/secret.json beliefs[]
summary_zh: 该信念是否可被证据证伪（布尔，可选）。
summary_en: Whether evidence could falsify the belief (optional boolean).
consequence_zh: 仅设定说明，不触发自动检定
consequence_en: Descriptive only; no automatic checks
