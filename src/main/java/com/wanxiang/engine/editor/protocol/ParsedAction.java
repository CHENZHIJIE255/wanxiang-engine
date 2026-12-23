package com.wanxiang.engine.editor.protocol;
import com.wanxiang.engine.editor.agent.AgentService;

import java.util.Map;

/** 解析后的模型动作（字段包内可见，供 AgentService 直接读取）。 */
public final class ParsedAction {
    public final ActionKind kind;
    public final String tool;
    public final Map<String, Object> args;
    public final String message;
    public final String thought;
    public final String error;
    public final String callId;

    public ParsedAction(ActionKind kind, String tool, Map<String, Object> args, String message, String thought, String error, String callId) {
        this.kind = kind;
        this.tool = tool;
        this.args = args;
        this.message = message;
        this.thought = thought;
        this.error = error;
        this.callId = callId;
    }

    public ParsedAction(ActionKind kind, String tool, Map<String, Object> args, String message, String thought, String error) {
        this(kind, tool, args, message, thought, error, null);
    }
}
