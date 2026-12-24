package com.wanxiang.engine.adapter.coordination;

import com.wanxiang.engine.service.coordination.ApplicationCoordinator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.Callable;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/** 应用协调端口的 Spring 适配器：ReentrantLock 提供全局回合串行锁，TransactionTemplate 提供短事务。 */
@Component
@RequiredArgsConstructor
public class SpringApplicationCoordinator implements ApplicationCoordinator {

    private final PlatformTransactionManager txManager;
    private final ReentrantLock turnLock = new ReentrantLock();

    @Override
    public <T> T withTurnLock(Callable<T> action) throws Exception {
        turnLock.lock();
        try {
            return action.call();
        } finally {
            turnLock.unlock();
        }
    }

    @Override
    public void runWithTurnLock(Runnable action) {
        turnLock.lock();
        try {
            action.run();
        } finally {
            turnLock.unlock();
        }
    }

    @Override
    public <T> T inTransaction(Supplier<T> action) {
        return new TransactionTemplate(txManager).execute(status -> action.get());
    }

    @Override
    public void runInTransaction(Runnable action) {
        new TransactionTemplate(txManager).executeWithoutResult(status -> action.run());
    }
}
