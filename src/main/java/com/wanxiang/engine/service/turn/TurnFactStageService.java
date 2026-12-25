package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.domain.secret.SecretClaim;
import com.wanxiang.engine.domain.secret.SecretExposure;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.MemoryPrefetchService;
import com.wanxiang.engine.service.NpcStatusService;
import com.wanxiang.engine.service.WanxiangTaskExecutor;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.secret.SecretClaimService;
import com.wanxiang.engine.service.secret.SecretExposureService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** 回合事实阶段：编排提示词上下文、并行记忆预取、GM 工具循环与玩家秘密暴露/指控检测。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TurnFactStageService {

    public record Result(String context, List<String> lookups, JsonNode factOut,
                         MemoryPrefetchService.PrefetchPlan prefetchPlan,
                         List<SecretExposure> secretExposures,
                         List<SecretClaim> secretClaims,
                         String antiStall) {}

    private final TurnFactPromptContext promptContext;
    private final TurnFactToolLoop toolLoop;
    private final NpcStatusService npcStatusService;
    private final MemoryPrefetchService memoryPrefetchService;
    private final WanxiangTaskExecutor taskExecutor;
    private final SecretExposureService secretExposureService;
    private final SecretClaimService secretClaimService;

    public Result run(SaveState st, String input) throws Exception {
        // ===== 事实层 GM：输出带角色 id 的 facts + deltas（不写渲染文字）=====
        npcStatusService.sanitizeNpcStatus(st);

        TurnFactPromptContext.Context prompt = promptContext.build(st, input);
        String context = prompt.context();
        String antiStall = prompt.antiStall();

        // 事实层 LLM 调用期间并行预取候选角色的轻量记忆切片；失败/超时自动退回按需查询
        CompletableFuture<MemoryPrefetchService.PrefetchPlan> prefetchFuture =
                CompletableFuture.supplyAsync(() -> {
                    try {
                        return memoryPrefetchService.prefetch(st, input);
                    } catch (Exception e) {
                        log.warn("记忆预取失败（将按需查询）：{}", e.getMessage());
                        return null;
                    }
                }, taskExecutor.executor());

        TurnFactToolLoop.Result loop = toolLoop.run(st, prompt.factsSystem(), context);
        JsonNode factOut = loop.factOut();
        List<String> lookups = loop.lookups();
        MemoryPrefetchService.PrefetchPlan prefetchPlan = awaitPrefetch(prefetchFuture);
        JsonNode baseFacts = factOut.path("facts");

        // 主角公开说出秘密：提前生成本回合“当前秘密暴露”台账，并并入过滤器授权
        List<SecretExposure> secretExposures = secretExposureService.detectPlayerExposures(st, input, baseFacts, factOut);
        if (!secretExposures.isEmpty()) {
            secretExposureService.mergeExposuresInMemory(st, secretExposures);
            log.info(PromptLabels.get("turn_pipeline.024"), secretExposures.size());
        }
        // 玩家未授权说出的秘密关键词：只记为 unverified claim（不授予任何角色秘密知识）
        List<SecretClaim> secretClaims = secretClaimService.detectPlayerClaims(st, input, baseFacts, factOut);
        if (!secretClaims.isEmpty()) {
            secretClaimService.mergeClaimsInMemory(st, secretClaims);
            log.info(PromptLabels.get("turn_pipeline.025"), secretClaims.size());
        }
        return new Result(context, lookups, factOut, prefetchPlan, secretExposures, secretClaims, antiStall);
    }

    private MemoryPrefetchService.PrefetchPlan awaitPrefetch(
            CompletableFuture<MemoryPrefetchService.PrefetchPlan> future) {
        try {
            return future.get(2, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.warn("记忆预取未在等待时间内完成，改用按需查询：{}", e.getMessage());
            future.cancel(true);
            return null;
        }
    }
}
