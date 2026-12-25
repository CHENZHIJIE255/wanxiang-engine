## text
stage: world_skeleton
scope: templates/{file}.json data.worldview[]
summary: 世界观条目文本。
consequence: 作为角色认知/偏见背景

## certainty
stage: world_skeleton
scope: templates/{file}.json data.worldview[]
summary: 该世界观的确信度（建议 0–1），描述性。
limit: 建议 0–1
consequence: 不自动校验范围

## falsifiable
stage: world_skeleton
scope: templates/{file}.json data.worldview[]
summary: 该世界观是否可被证伪（描述性布尔）。
consequence: 不触发自动检定
