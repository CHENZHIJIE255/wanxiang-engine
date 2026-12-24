package com.wanxiang.engine.service.store;

import com.wanxiang.engine.domain.actor.Attitude;

import java.util.List;

/** 角色态度/好感持久化端口。 */
public interface AttitudeStore {

    List<Attitude> findAll();

    long count();

    List<Attitude> findByObserverIdAndTargetId(String observerId, String targetId);

    Attitude save(Attitude attitude);

    List<Attitude> saveAll(List<Attitude> attitudes);

    void delete(Attitude attitude);

    void deleteAll();
}
