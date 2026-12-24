package com.wanxiang.engine.web;

import com.wanxiang.engine.service.player.PlayerQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 玩家视角只读接口：状态、元信息、事实/线索、印象、场面、记忆与事件日志。 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class PlayerReadController {

    private final PlayerQueryService playerQueryService;

    @GetMapping("/state")
    public Map<String, Object> state() {
        return playerQueryService.state();
    }

    @GetMapping("/meta")
    public Map<String, Object> meta() {
        return playerQueryService.meta();
    }

    @GetMapping("/facts")
    public Map<String, Object> facts() {
        return playerQueryService.facts();
    }

    @GetMapping("/impressions")
    public Map<String, Object> impressions() {
        return playerQueryService.impressions();
    }

    @GetMapping("/scene")
    public Map<String, Object> scene() throws Exception {
        return playerQueryService.scene();
    }

    @GetMapping("/memories")
    public List<Map<String, Object>> memories(@RequestParam(required = false) String actorId) {
        return playerQueryService.memories(actorId);
    }

    @GetMapping("/events")
    public List<Map<String, Object>> events() {
        return playerQueryService.events();
    }
}
