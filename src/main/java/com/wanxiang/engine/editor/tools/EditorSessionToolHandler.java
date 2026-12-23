package com.wanxiang.engine.editor.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.editor.protocol.ToolOutcome;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 编辑器 Agent 计划与向用户提问类工具。 */
final class EditorSessionToolHandler {

    private final ObjectMapper om;

    EditorSessionToolHandler(ObjectMapper om) {
        this.om = om;
    }

    @SuppressWarnings("unchecked")
    ToolOutcome toolUpdatePlan(Map<String, Object> args) {
        Object raw = args.containsKey("plan") ? args.get("plan") : args.get("items");
        if (!(raw instanceof List<?> list)) return ToolOutcome.fail("INVALID_ARGUMENT", "plan must be an array of {title, status}", "Pass plan as an array of objects with title and status fields.");
        List<Map<String, Object>> plan = new ArrayList<>();
        int idx = 1;
        for (Object item : list) {
            if (plan.size() >= 30) break;
            String title;
            String status = "pending";
            if (item instanceof Map<?, ?> m) {
                Object tv = m.get("title");
                if (tv == null) tv = m.get("name");
                title = tv == null ? "" : String.valueOf(tv);
                if (m.get("status") != null) status = EditorPlanUtils.normalizePlanStatus(String.valueOf(m.get("status")));
            } else {
                title = item == null ? "" : String.valueOf(item);
            }
            title = title == null ? "" : title.trim();
            if (title.isEmpty()) continue;
            if (title.length() > 200) title = title.substring(0, 200);
            Map<String, Object> step = new LinkedHashMap<>();
            step.put("id", "p" + idx++);
            step.put("title", title);
            step.put("status", status);
            plan.add(step);
        }
        if (plan.isEmpty()) return ToolOutcome.fail("plan must contain at least one item with a title");
        ToolOutcome outcome = ToolOutcome.ok(EditorToolSupport.toJsonSafe(om, Map.of("updated", true, "plan", plan)));
        outcome.plan = plan;
        return outcome;
    }


    ToolOutcome toolAskUser(Map<String, Object> args) {
        String question = EditorArgUtils.arg(args, "question", "message", "text").trim();
        if (question.isEmpty()) return ToolOutcome.fail("MISSING_ARGUMENT", "question is required", "Provide one concise question for the user.");
        List<String> options = new ArrayList<>();
        Object rawOpts = args.get("options");
        if (rawOpts instanceof List<?> list) {
            for (Object o : list) if (o != null && options.size() < 8) options.add(String.valueOf(o));
        }
        Map<String, Object> ask = new LinkedHashMap<>();
        ask.put("question", question);
        ask.put("options", options);
        ToolOutcome outcome = ToolOutcome.ok(question);
        outcome.ask = ask;
        return outcome;
    }

}
