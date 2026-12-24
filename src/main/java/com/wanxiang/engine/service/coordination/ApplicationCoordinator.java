package com.wanxiang.engine.service.coordination;

import java.util.concurrent.Callable;
import java.util.function.Supplier;

/** 应用协调端口：统一承载全局回合串行锁与短事务边界，业务服务不直接依赖锁/事务实现。 */
public interface ApplicationCoordinator {

    <T> T withTurnLock(Callable<T> action) throws Exception;

    void runWithTurnLock(Runnable action);

    <T> T inTransaction(Supplier<T> action);

    void runInTransaction(Runnable action);
}
