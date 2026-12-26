package com.wanxiang.engine.domain.combat;

/** 战斗结束时为单个 AI 准备的主观记忆草稿；只有通过 LLM 门禁的才会在提交事务中落库。 */
public record CombatMemoryDraft(
        String actorId,
        String note,
        String emotion,
        double salience,
        boolean aiGenerated
) {
    public CombatMemoryDraft {
        if (actorId == null || actorId.isBlank()) throw new IllegalArgumentException("actorId is required");
        actorId = actorId.trim();
        if (note == null || note.isBlank()) throw new IllegalArgumentException("note is required");
        note = note.trim();
        if (note.length() > 240) note = note.substring(0, 240);
        emotion = emotion == null ? "" : emotion.trim();
        if (emotion.length() > 20) emotion = emotion.substring(0, 20);
        if (Double.isNaN(salience) || salience < 0.0 || salience > 1.0) {
            throw new IllegalArgumentException("salience must be between 0 and 1");
        }
    }
}
