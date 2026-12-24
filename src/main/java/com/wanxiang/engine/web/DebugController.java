package com.wanxiang.engine.web;

import com.wanxiang.engine.service.context.DebugQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 调试接口：默认关闭，仅当 wanxiang.debug.enabled=true 时注册，避免泄露 GM 资料/提示词 */
@RestController
@RequestMapping("/api/debug")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "wanxiang.debug.enabled", havingValue = "true")
public class DebugController {

    private final DebugQueryService debugQueryService;

    @GetMapping("/doc")
    public Map<String, Object> debugDoc(@RequestParam String id) {
        return debugQueryService.debugDoc(id);
    }

    @GetMapping("/prompts")
    public Map<String, Object> debugPrompts(@RequestParam(required = false) String narration) throws Exception {
        return debugQueryService.debugPrompts(narration);
    }
}
