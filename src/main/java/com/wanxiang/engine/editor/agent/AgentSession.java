package com.wanxiang.engine.editor.agent;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 编辑器 Agent 会话：持久化在 <draftDir>/.agent/sessions/<sessionId>.json（隐藏目录，不随发布/导出） */
@Data
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class AgentSession {
    private String id;
    private String draftId;
    private String title;
    private String createdAt;
    private String updatedAt;
    /** idle | running | waiting_user | cancelled | error */
    private String status = "idle";
    private String lastError;
    private List<Map<String, Object>> messages = new ArrayList<>();
    private List<Map<String, Object>> plan = new ArrayList<>();
    private Map<String, Object> usage = new LinkedHashMap<>();
}
