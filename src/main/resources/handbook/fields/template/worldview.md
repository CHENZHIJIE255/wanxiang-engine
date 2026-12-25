# template.worldview

## text
stage: world_skeleton
required: false
scope: templates/<file>.json data.worldview[]
summary_zh: 世界观条目文本。
summary_en: Worldview claim text.
consequence_zh: 作为角色认知/偏见背景
consequence_en: Cognitive background/biases

## certainty
stage: world_skeleton
required: false
scope: templates/<file>.json data.worldview[]
summary_zh: 该世界观的确信度（建议 0–1），描述性。
summary_en: Confidence in the worldview claim (0-1 recommended), descriptive.
limit_zh: 建议 0–1
limit_en: 0-1 recommended
consequence_zh: 不自动校验范围
consequence_en: Not range-validated

## falsifiable
stage: world_skeleton
required: false
scope: templates/<file>.json data.worldview[]
summary_zh: 该世界观是否可被证伪（描述性布尔）。
summary_en: Whether the worldview claim is falsifiable (descriptive boolean).
consequence_zh: 不触发自动检定
consequence_en: No automatic checks
