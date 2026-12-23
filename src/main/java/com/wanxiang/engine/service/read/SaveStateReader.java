package com.wanxiang.engine.service.read;

import java.util.Optional;

/** 存档只读端口：读路径使用 SaveStateView，写路径继续由 Repo/Applier 拥有。 */
public interface SaveStateReader {

    Optional<SaveStateView> current();

    Optional<SaveStateView> load(String slot);
}
