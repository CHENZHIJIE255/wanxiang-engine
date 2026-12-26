package com.wanxiang.engine.domain.combat;

/** 推进到 turnOrder 下一行动者；轮完一圈 roundNo + 1。 */
public record AdvanceTurnCommand() implements CombatCommand {
}
