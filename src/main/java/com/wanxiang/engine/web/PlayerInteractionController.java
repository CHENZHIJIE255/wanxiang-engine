package com.wanxiang.engine.web;

import com.wanxiang.engine.service.player.PlayerInteractionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 玩家主导的社交互动：向 AI 角色提交劝说提案、回应提案与私聊消息。 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class PlayerInteractionController {

    private final PlayerInteractionService playerInteractionService;

    /** 玩家向 AI 角色发出劝说提议：只创建 pending 提案，目标 AI 下一回合自行决定 */
    @PostMapping("/proposals")
    public Map<String, Object> submitProposal(@RequestBody(required = false) Map<String, Object> body) throws Exception {
        return playerInteractionService.submitProposal(body);
    }

    /** 玩家对角色提出的劝说提案做决定：接受/有条件接受/拒绝 */
    @PostMapping("/proposals/{proposalId}/decision")
    public Map<String, Object> decideProposal(@PathVariable String proposalId,
                                              @RequestBody(required = false) Map<String, Object> body) throws Exception {
        return playerInteractionService.decideProposal(proposalId, body);
    }

    /** 玩家主动发起私聊（无轮数上限，仅长度与知识权限校验；下一回合由目标角色 Agent 收到） */
    @PostMapping("/private-messages")
    public Map<String, Object> sendPrivateMessage(@RequestBody(required = false) Map<String, Object> body) throws Exception {
        return playerInteractionService.sendPrivateMessage(body);
    }

    /** 玩家回复发给自己的私聊消息（无轮数上限；下一回合由目标角色 Agent 收到） */
    @PostMapping("/private-messages/{messageId}/reply")
    public Map<String, Object> replyPrivateMessage(@PathVariable String messageId,
                                                   @RequestBody(required = false) Map<String, Object> body) throws Exception {
        return playerInteractionService.replyPrivateMessage(messageId, body);
    }
}
