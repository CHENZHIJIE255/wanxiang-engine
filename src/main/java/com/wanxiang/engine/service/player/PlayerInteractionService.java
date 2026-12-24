package com.wanxiang.engine.service.player;

import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.PrivateMessageService;
import com.wanxiang.engine.service.character.CharacterGoalService;
import com.wanxiang.engine.service.coordination.ApplicationCoordinator;
import com.wanxiang.engine.service.turn.TurnPipeline;
import com.wanxiang.engine.service.turn.TurnSnapshotService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;

/** 玩家主导的社交互动：劝说提案、提案决策与私聊消息。 */
@Service
@RequiredArgsConstructor
public class PlayerInteractionService {

    private final ApplicationCoordinator coordinator;
    private final SaveStateStore saveStateStore;
    private final CharacterGoalService characterGoalService;
    private final PrivateMessageService privateMessageService;
    private final TurnSnapshotService turnSnapshotService;

    /** 玩家向 AI 角色发出劝说提议：只创建 pending 提案，目标 AI 下一回合自行决定 */
    public Map<String, Object> submitProposal(Map<String, Object> body) throws Exception {
        return coordinator.withTurnLock(() -> {
            SaveState st = saveStateStore.find(TurnPipeline.SLOT)
                    .orElseThrow(() -> new IllegalStateException("No save found"));
            Map<String, Object> result = characterGoalService.submitPlayerProposal(st, body);
            saveStateStore.save(st);
            turnSnapshotService.captureCurrentSnapshot();
            return result;
        });
    }

    /** 玩家对角色提出的劝说提案做决定：接受/有条件接受/拒绝 */
    public Map<String, Object> decideProposal(String proposalId, Map<String, Object> body) throws Exception {
        return coordinator.withTurnLock(() -> {
            SaveState st = saveStateStore.find(TurnPipeline.SLOT)
                    .orElseThrow(() -> new IllegalStateException("No save found"));
            Map<String, Object> result = characterGoalService.decidePlayerProposal(st, proposalId, body);
            saveStateStore.save(st);
            turnSnapshotService.captureCurrentSnapshot();
            return result;
        });
    }

    /** 玩家主动发起私聊（无轮数上限，仅长度与知识权限校验；下一回合由目标角色 Agent 收到） */
    public Map<String, Object> sendPrivateMessage(Map<String, Object> body) throws Exception {
        return coordinator.withTurnLock(() -> {
            SaveState st = saveStateStore.find(TurnPipeline.SLOT)
                    .orElseThrow(() -> new IllegalStateException("No save found"));
            String target = body == null || body.get("target") == null ? "" : String.valueOf(body.get("target"));
            String text = body == null || body.get("text") == null ? "" : String.valueOf(body.get("text"));
            Map<String, Object> result = privateMessageService.sendPlayerMessage(st, target, text);
            saveStateStore.save(st);
            turnSnapshotService.captureCurrentSnapshot();
            return result;
        });
    }

    /** 玩家回复发给自己的私聊消息（无轮数上限；下一回合由目标角色 Agent 收到） */
    public Map<String, Object> replyPrivateMessage(String messageId, Map<String, Object> body) throws Exception {
        return coordinator.withTurnLock(() -> {
            SaveState st = saveStateStore.find(TurnPipeline.SLOT)
                    .orElseThrow(() -> new IllegalStateException("No save found"));
            String text = body == null || body.get("text") == null ? "" : String.valueOf(body.get("text"));
            Map<String, Object> result = privateMessageService.applyPlayerReply(st, messageId, text);
            saveStateStore.save(st);
            turnSnapshotService.captureCurrentSnapshot();
            return result;
        });
    }
}
