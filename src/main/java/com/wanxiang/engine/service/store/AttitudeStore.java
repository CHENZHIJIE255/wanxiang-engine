package com.wanxiang.engine.service.store;

import com.wanxiang.engine.entity.Attitude;

import java.util.List;

/** 角色态度/好感持久化端口。 */
public interface AttitudeStore {

    List<Attitude> findAll();

    List<Attitude> saveAll(List<Attitude> attitudes);

    void delete(Attitude attitude);

    void deleteAll();
}
