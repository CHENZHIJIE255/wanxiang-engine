package com.wanxiang.engine.web;

import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.repo.SaveRepo;
import com.wanxiang.engine.service.PrivateMessageService;
import com.wanxiang.engine.service.character.CharacterGoalService;
import com.wanxiang.engine.service.turn.TurnPipeline;
import com.wanxiang.engine.service.turn.TurnSnapshotService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 玩家主导的社交互动：向 AI 角色提交劝说提案、回应提案与私聊消息。 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class PlayerInteractionController {

    private final TurnPipeline pipeline;
    private final SaveRepo saveRepo;
    private final CharacterGoalService characterGoalService;
    private final PrivateMessageService privateMessageService;
    private final TurnSnapshotService turnSnapshotService;

    /** 玩家向 AI 角色发出劝说提议：只创建 pending 提案，目标 AI 下一回合自行决定 */
    @PostMapping("/proposals")
    public Map<String, Object> submitProposal(@RequestBody(required = false) Map<String, Object> body) throws Exception {
        return pipeline.withTurnLock(() -> {
            SaveState st = saveRepo.findById(TurnPipeline.SLOT)
                    .orElseThrow(() -> new IllegalStateException("No save found"));
            Map<String, Object> result = characterGoalService.submitPlayerProposal(st, body);
            saveRepo.save(st);
            turnSnapshotService.captureCurrentSnapshot();
            return result;
        });
    }

    /** 玩家对角色提出的劝说提案做决定：接受/有条件接受/拒绝 */
    @PostMapping("/proposals/{proposalId}/decision")
    public Map<String, Object> decideProposal(@PathVariable String proposalId,
                                              @RequestBody(required = false) Map<String, Object> body) throws Exception {
        return pipeline.withTurnLock(() -> {
            SaveState st = saveRepo.findById(TurnPipeline.SLOT)
                    .orElseThrow(() -> new IllegalStateException("No save found"));
            Map<String, Object> result = characterGoalService.decidePlayerProposal(st, proposalId, body);
            saveRepo.save(st);
            turnSnapshotService.captureCurrentSnapshot();
            return result;
        });
    }

    /** 玩家主动发起私聊（无轮数上限，仅长度与知识权限校验；下一回合由目标角色 Agent 收到） */
    @PostMapping("/private-messages")
    public Map<String, Object> sendPrivateMessage(@RequestBody(required = false) Map<String, Object> body) throws Exception {
        return pipeline.withTurnLock(() -> {
            SaveState st = saveRepo.findById(TurnPipeline.SLOT)
                    .orElseThrow(() -> new IllegalStateException("No save found"));
            String target = body == null || body.get("target") == null ? "" : String.valueOf(body.get("target"));
            String text = body == null || body.get("text") == null ? "" : String.valueOf(body.get("text"));
            Map<String, Object> result = privateMessageService.sendPlayerMessage(st, target, text);
            saveRepo.save(st);
            turnSnapshotService.captureCurrentSnapshot();
            return result;
        });
    }

    /** 玩家回复发给自己的私聊消息（无轮数上限；下一回合由目标角色 Agent 收到） */
    @PostMapping("/private-messages/{messageId}/reply")
    public Map<String, Object> replyPrivateMessage(@PathVariable String messageId,
                                                   @RequestBody(required = false) Map<String, Object> body) throws Exception {
        return pipeline.withTurnLock(() -> {
            SaveState st = saveRepo.findById(TurnPipeline.SLOT)
                    .orElseThrow(() -> new IllegalStateException("No save found"));
            String text = body == null || body.get("text") == null ? "" : String.valueOf(body.get("text"));
            Map<String, Object> result = privateMessageService.applyPlayerReply(st, messageId, text);
            saveRepo.save(st);
            turnSnapshotService.captureCurrentSnapshot();
            return result;
        });
    }
}
