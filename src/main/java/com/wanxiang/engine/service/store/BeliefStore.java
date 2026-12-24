package com.wanxiang.engine.service.store;

import com.wanxiang.engine.domain.actor.Belief;

import java.util.List;

/** 角色信念持久化端口。 */
public interface BeliefStore {

    Belief save(Belief belief);

    List<Belief> saveAll(List<Belief> beliefs);

    List<Belief> findAll();

    List<Belief> findByHolderId(String holderId);

    void delete(Belief belief);

    void deleteAll();
}
