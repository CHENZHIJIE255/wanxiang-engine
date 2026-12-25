## text
stage: characters
scope: characters/{dir}/secret.json beliefs[]
summary: 信念内容（角色认为/相信的事情）。
limit: 非空
consequence: 进入角色视角作为认知边界；运行时 belief_updates 可修改
related: fields.character.secret.beliefs

## layer
stage: characters
scope: characters/{dir}/secret.json beliefs[]
summary: 信念层次：CORE_WORLDVIEW / CURRENT / COMMON，默认 CURRENT。
consequence: 影响角色对事件的解释框架；非法值阻断校验

## certainty
stage: characters
scope: characters/{dir}/secret.json beliefs[]
summary: 对信念的确信度（0–1），默认 0.7。
limit: 0–1
consequence: 超出范围阻断校验；影响角色扮演中坚持/动摇程度

## truthValue
stage: characters
scope: characters/{dir}/secret.json beliefs[]
summary: 客观真值：TRUE / FALSE / UNKNOWN，默认 UNKNOWN。
consequence: 区分角色误信与事实；非法值阻断校验

## source
stage: characters
scope: characters/{dir}/secret.json beliefs[]
summary: 信念来源说明（谁说的/哪里看到的）。
consequence: 作为角色资料/扮演线索，不自动建立事实

## falsifiable
stage: characters
scope: characters/{dir}/secret.json beliefs[]
summary: 该信念是否可被证据证伪（布尔，可选）。
consequence: 仅设定说明，不触发自动检定
