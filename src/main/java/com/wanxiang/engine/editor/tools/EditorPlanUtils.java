package com.wanxiang.engine.editor.tools;

import java.util.Locale;

/** 编辑器计划状态归一化工具。 */
public final class EditorPlanUtils {

    private EditorPlanUtils() {}

    public static String normalizePlanStatus(String raw) {
        String s = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        return switch (s) {
            case "in_progress", "inprogress", "doing", "active" -> "in_progress";
            case "done", "completed", "complete", "finished" -> "done";
            case "blocked", "waiting", "need_user" -> "blocked";
            default -> "pending";
        };
    }
}
