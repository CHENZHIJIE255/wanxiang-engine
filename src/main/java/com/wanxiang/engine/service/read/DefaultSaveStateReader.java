package com.wanxiang.engine.service.read;

import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.turn.TurnPipeline;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Optional;

/** SaveStateReader 默认实现：通过 SaveStateStore 读取领域状态并生成独立 SaveStateView 快照。 */
@Service
@RequiredArgsConstructor
public class DefaultSaveStateReader implements SaveStateReader {

    private final SaveStateStore saveStateStore;

    @Override
    public Optional<SaveStateView> current() {
        return load(TurnPipeline.SLOT);
    }

    @Override
    public Optional<SaveStateView> load(String slot) {
        if (slot == null || slot.isBlank()) return Optional.empty();
        return saveStateStore.find(slot).map(this::toView);
    }

    private SaveStateView toView(SaveState st) {
        return new SaveStateView(st.getSlot(), st.getDay(), st.getHour(), st.getMinute(),
                st.getLocationId(), st.getPlayerId(), st.getChapter(), st.getUpdatedAt(),
                SaveStateData.snapshot(st.getData()));
    }
}
