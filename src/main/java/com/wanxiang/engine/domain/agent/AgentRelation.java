package com.wanxiang.engine.domain.agent;

import java.util.ArrayList;
import java.util.List;

/** 角色 Agent 产出的认知/关系变化；解析阶段可为 raw，通过闸门后携带 observer/subject 等规范化字段。 */
public record AgentRelation(
        String observer,
        String subjectRaw,
        String subject,
        String topic,
        String from,
        String to,
        String attitude,
        String knownAs,
        Boolean knowsIdentity,
        String secretId,
        List<String> knownSecretIds,
        String how,
        String confidence,
        Double importance,
        Boolean keyEvent) {
    public AgentRelation {
        observer = blankToNull(observer);
        subjectRaw = blankToNull(subjectRaw);
        subject = blankToNull(subject);
        topic = blankToNull(topic);
        from = blankToNull(from);
        to = blankToNull(to);
        attitude = blankToNull(attitude);
        knownAs = blankToNull(knownAs);
        secretId = blankToNull(secretId);
        knownSecretIds = copyIds(knownSecretIds);
        how = blankToNull(how);
        confidence = blankToNull(confidence);
    }

    private static String blankToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static List<String> copyIds(List<String> values) {
        if (values == null || values.isEmpty()) return null;
        List<String> out = new ArrayList<>();
        for (String value : values) {
            String id = blankToNull(value);
            if (id != null) out.add(id);
        }
        return out.isEmpty() ? null : List.copyOf(out);
    }
}
