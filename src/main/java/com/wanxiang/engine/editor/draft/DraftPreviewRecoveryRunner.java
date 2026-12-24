package com.wanxiang.engine.editor.draft;

import com.wanxiang.engine.service.coordination.ApplicationCoordinator;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import com.wanxiang.engine.service.turn.TurnSnapshotService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 启动时恢复被异常中断的草稿试玩：先于核心剧本运行时初始化执行，
 * 让 service 层不需要反向依赖 editor 模块。
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class DraftPreviewRecoveryRunner implements ApplicationRunner {

    private final DraftPreviewService previewService;
    private final ApplicationCoordinator coordinator;
    private final ScenarioRuntimePaths runtimePaths;
    private final TurnSnapshotService turnSnapshotService;

    @Override
    public void run(ApplicationArguments args) {
        try {
            coordinator.withTurnLock(() -> {
                if (previewService.recoverInterruptedPreview()) {
                    String restoredId = runtimePaths.activeScenarioId();
                    try {
                        turnSnapshotService.exportPlayState(runtimePaths.playStateDir(restoredId));
                    } catch (Exception e) {
                        log.warn("恢复试玩前的剧本后保存进度包失败（不影响游玩）：{}", e.getMessage());
                    }
                }
                return null;
            });
        } catch (Exception e) {
            log.warn("启动恢复草稿试玩失败：{}", e.getMessage());
        }
    }
}
