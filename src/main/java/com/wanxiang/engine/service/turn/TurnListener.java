package com.wanxiang.engine.service.turn;

/** 回合进度监听：SSE 接口用它推送阶段变化，最终叙事只在 result 中一次性返回 */
public interface TurnListener {

    TurnListener NONE = new TurnListener() {};

    /** 阶段标识：preparing / facts / characters / narrative / state / review / apply */
    default void onStage(String stage) {}
}
