package com.wanxiang.engine.editor.protocol;

import java.util.List;
import java.util.Map;

public final class ToolOutcome {
    public boolean ok = true;
    public String result = "";
    public String errorCode = "";
    public String errorHint = "";
    public Map<String, Object> ask;
    public List<Map<String, Object>> plan;

    public static ToolOutcome ok(String result) {
        ToolOutcome o = new ToolOutcome();
        o.result = result == null ? "" : result;
        return o;
}

    public static ToolOutcome fail(String message) {
        return fail("TOOL_ERROR", message, "");
}

    public static ToolOutcome fail(String code, String message, String hint) {
        ToolOutcome o = new ToolOutcome();
        o.ok = false;
        o.errorCode = code == null ? "" : code;
        o.result = message == null ? "Tool failed" : message;
        o.errorHint = hint == null ? "" : hint;
        return o;
}
    }

