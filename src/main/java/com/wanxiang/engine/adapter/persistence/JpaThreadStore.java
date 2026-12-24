package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.entity.ThreadItem;
import com.wanxiang.engine.repo.ThreadRepo;
import com.wanxiang.engine.service.store.ThreadStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** ThreadStore 的 JPA 适配器。 */
@Component
@RequiredArgsConstructor
public class JpaThreadStore implements ThreadStore {

    private final ThreadRepo threadRepo;

    @Override
    public List<ThreadItem> findAll() {
        return threadRepo.findAll();
    }

    @Override
    public List<ThreadItem> saveAll(List<ThreadItem> threads) {
        return threadRepo.saveAll(threads);
    }

    @Override
    public void deleteAll() {
        threadRepo.deleteAll();
    }
}
