package com.wanxiang.engine.scenario;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 所有剧本 JavaBean 的基类：未知字段不静默丢弃，而是收进 extra。
 * - 加载/同步：extra 通过 @JsonAnyGetter 保留到 Actor.data 等 JSON 列，保证向前兼容；
 * - 校验/编辑器：可读取 extra 报告未知字段（常见于拼写错误）。
 */
public abstract class Extensible {

    private final Map<String, Object> extra = new LinkedHashMap<>();

    @JsonAnySetter
    public void putExtra(String key, Object value) {
        if (key != null) extra.put(key, value);
    }

    @JsonIgnore
    public Map<String, Object> getExtra() {
        return extra;
    }

    @JsonAnyGetter
    public Map<String, Object> anyExtra() {
        return extra;
    }

    @JsonIgnore
    public boolean hasExtra() {
        return !extra.isEmpty();
    }
}
