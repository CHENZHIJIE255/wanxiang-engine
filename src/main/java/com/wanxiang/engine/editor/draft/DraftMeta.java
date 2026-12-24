package com.wanxiang.engine.editor.draft;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.LinkedHashMap;
import java.util.Map;

/** 草稿元信息：保存在 <draftDir>/.draft.json，不随正式剧本发布/导出 */
@Data
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class DraftMeta {
    public static final int CURRENT_FORMAT_VERSION = 1;

    private int formatVersion = CURRENT_FORMAT_VERSION;
    private String draftId;
    private String name;
    private String sourceScenarioId;
    private String language = "zh-CN";
    private String description;
    private int revision;
    private String createdAt;
    private String updatedAt;
    private Map<String, Object> lastValidation = new LinkedHashMap<>();
}
