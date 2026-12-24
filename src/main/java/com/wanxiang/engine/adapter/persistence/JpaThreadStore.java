package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.domain.thread.ThreadItem;
import com.wanxiang.engine.repo.ThreadRepo;
import com.wanxiang.engine.service.store.ThreadStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** ThreadStore 的 JPA 适配器：领域 ThreadItem 与实体通过 ThreadItemMapper 隔离。 */
@Component
@RequiredArgsConstructor
public class JpaThreadStore implements ThreadStore {

    private final ThreadRepo threadRepo;
    private final ThreadItemMapper mapper;

    @Override
    public List<ThreadItem> findAll() {
        return threadRepo.findAll().stream().map(mapper::toDomain).toList();
    }

    @Override
    public List<ThreadItem> saveAll(List<ThreadItem> threads) {
        return threadRepo.saveAll(threads.stream().map(mapper::toEntity).toList())
                .stream().map(mapper::toDomain).toList();
    }

    @Override
    public void deleteAll() {
        threadRepo.deleteAll();
    }
}
