package com.wanxiang.engine.service;

import com.wanxiang.engine.domain.actor.Attitude;
import com.wanxiang.engine.service.store.AttitudeStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/** 态度打分：Σ(sentiment × confidence × 时间衰减) + 后续接价值观修正 */
@Service
@RequiredArgsConstructor
public class AttitudeService {

    private final AttitudeStore attitudeStore;

    public List<Attitude> entries(String observerId, String targetId) {
        return attitudeStore.findByObserverIdAndTargetId(observerId, targetId);
    }

    /** 简化版总分，先用线性求和 */
    public double score(String observerId, String targetId, int currentDay) {
        double sum = 0;
        for (Attitude a : entries(observerId, targetId)) {
            double age = Math.max(0, currentDay - a.getDay());
            double decay = 1.0 / (1.0 + age * 0.05);
            sum += a.getSentiment() * a.getConfidence() * decay;
        }
        return sum;
    }
}
