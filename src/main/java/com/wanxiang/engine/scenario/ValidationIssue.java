package com.wanxiang.engine.scenario;

/**
 * 结构化校验问题：error / warning 分级，带稳定 code、文件路径与字段定位。
 * 供编辑器、草稿试玩/发布门禁与导入校验共用。
 */
public record ValidationIssue(String severity, String code, String path, String field, String message) {

    public static ValidationIssue error(String code, String path, String field, String message) {
        return new ValidationIssue("error", code, path == null ? "" : path, field == null ? "" : field, message);
    }

    public static ValidationIssue warning(String code, String path, String field, String message) {
        return new ValidationIssue("warning", code, path == null ? "" : path, field == null ? "" : field, message);
    }
}
