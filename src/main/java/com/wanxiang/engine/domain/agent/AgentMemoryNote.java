package com.wanxiang.engine.domain.agent;

/** 角色 Agent 本回合产出的主观记忆片段。 */
public record AgentMemoryNote(String note, String emotion, double salience) {}
