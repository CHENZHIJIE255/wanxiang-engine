package com.wanxiang.engine.service.read;

import java.util.List;
import java.util.Optional;

/** 角色只读端口：读路径使用 ActorView，写路径继续由 Repo/Applier 拥有。 */
public interface ActorReader {

    Optional<ActorView> find(String idOrName);

    List<ActorView> allIndividuals();

    List<ActorView> regions();

    List<ActorView> factions();

    long count();

    boolean existsById(String id);

    List<ActorView> all();
}
