package com.wanxiang.engine.web;

import com.wanxiang.engine.service.RegionCodexService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 玩家统一图鉴：只返回玩家已知的地区、派系、物品与人物。 */
@RestController
@RequestMapping("/api/codex")
@RequiredArgsConstructor
public class CodexController {

    private final RegionCodexService regionCodexService;

    @GetMapping
    public Map<String, Object> codex() {
        return regionCodexService.playerCodex();
    }

    @GetMapping("/regions")
    public Map<String, Object> regionCodex() {
        return regionCodexService.playerRegionCodex();
    }
}
