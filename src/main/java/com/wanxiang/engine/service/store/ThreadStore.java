package com.wanxiang.engine.service.store;

import com.wanxiang.engine.domain.thread.ThreadItem;

import java.util.List;

/** 线程/私聊线程持久化端口。 */
public interface ThreadStore {

    List<ThreadItem> findAll();

    List<ThreadItem> saveAll(List<ThreadItem> threads);

    void deleteAll();
}
