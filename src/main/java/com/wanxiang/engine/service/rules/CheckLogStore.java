package com.wanxiang.engine.service.rules;

import com.wanxiang.engine.domain.rules.CheckResult;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.state.SaveStateData;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** 检定日志存储：append-only 裁剪最新 N 条，随 SaveState.data 快照/回滚。 */
@Component
public class CheckLogStore {

    public static final int MAX_ENTRIES = 50;

    public List<CheckResult> recent(SaveState st) {
        if (st == null) return List.of();
        return SaveStateData.of(st).checkLog();
    }

    public void append(SaveState st, CheckResult result) {
        if (st == null || result == null) return;
        List<CheckResult> list = new ArrayList<>(recent(st));
        list.add(result);
        if (list.size() > MAX_ENTRIES) {
            list = new ArrayList<>(list.subList(list.size() - MAX_ENTRIES, list.size()));
        }
        SaveStateData.of(st).checkLog(list);
    }

    public void clear(SaveState st) {
        if (st == null) return;
        SaveStateData.of(st).checkLog(List.of());
    }
}
