package com.wanxiang.engine.scenario;

import com.wanxiang.engine.handbook.HandbookDoc;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 所有剧本模型 JavaBean 的基类：
 * - 固定字段之外的作者数据统一放在 JSON 固定位置 "extra" 对象中，引擎不解释其内容；
 * - 其他任意位置的未知字段只收集用于校验报 unknown_field，不再序列化/透传进运行时。
 */
@HandbookDoc("fields/extensible")
public abstract class Extensible {

    /** 作者扩展区（固定位置 extra）；内容按原样保留，引擎不解释。 */
    @JsonProperty("extra")
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private Map<String, Object> extra = new LinkedHashMap<>();

    /** 仅用于校验的未知字段收集器，不参与序列化。 */
    @JsonIgnore
    private final Map<String, Object> unknownFields = new LinkedHashMap<>();

    @JsonAnySetter
    public void putUnknownField(String key, Object value) {
        if (key != null) unknownFields.put(key, value);
    }

    @JsonIgnore
    public Map<String, Object> getUnknownFields() {
        return Collections.unmodifiableMap(unknownFields);
    }

    @JsonIgnore
    public boolean hasUnknownFields() {
        return !unknownFields.isEmpty();
    }

    public Map<String, Object> getExtra() {
        return extra;
    }

    public void setExtra(Map<String, Object> value) {
        this.extra = value == null ? new LinkedHashMap<>() : new LinkedHashMap<>(value);
    }

    @JsonIgnore
    public boolean hasExtra() {
        return !extra.isEmpty();
    }
}
