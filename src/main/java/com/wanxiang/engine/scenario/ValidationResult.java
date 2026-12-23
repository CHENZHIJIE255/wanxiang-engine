package com.wanxiang.engine.scenario;

import java.util.ArrayList;
import java.util.List;

/** 结构化校验结果：errors 为阻断项，warnings 为提示项；两者均带路径/字段定位 */
public class ValidationResult {

    private final List<ValidationIssue> errors;
    private final List<ValidationIssue> warnings;

    public ValidationResult(List<ValidationIssue> errors, List<ValidationIssue> warnings) {
        this.errors = errors == null ? new ArrayList<>() : List.copyOf(errors);
        this.warnings = warnings == null ? new ArrayList<>() : List.copyOf(warnings);
    }

    public boolean isValid() {
        return errors.isEmpty();
    }

    public List<ValidationIssue> getErrors() {
        return errors;
    }

    public List<ValidationIssue> getWarnings() {
        return warnings;
    }

    public int getErrorCount() {
        return errors.size();
    }

    public int getWarningCount() {
        return warnings.size();
    }

    public List<String> errorMessages() {
        List<String> out = new ArrayList<>();
        for (ValidationIssue issue : errors) out.add(issue.message());
        return out;
    }
}
