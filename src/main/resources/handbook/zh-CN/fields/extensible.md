## extra
stage: any
scope: every model object
summary: 作者扩展区：固定 JSON 键 extra 下的任意对象，引擎不解释内容。
limit: 必须是 JSON 对象；随草稿文件受 2MB 上限约束
consequence: 原样保留/序列化，不参与校验规则、运行时机制或提示词；固定位置之外的未知字段仍报 unknown_field 且不进入运行时
related: rules.unknown_fields, constraints.extra_extension, concepts.author_extra
