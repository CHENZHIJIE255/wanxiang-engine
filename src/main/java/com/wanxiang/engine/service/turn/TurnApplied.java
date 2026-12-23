package com.wanxiang.engine.service.turn;

import java.util.List;
import java.util.Map;

/** 事务内应用回合后的结果摘要。 */
public record TurnApplied(int turnNo, int day, int hour, int minute,
                          Object nodeOrd, String ending, List<String> eventIds,
                          List<Map<String, Object>> scheduledEvents) {}
