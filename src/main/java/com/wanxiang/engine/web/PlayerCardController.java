package com.wanxiang.engine.web;

import com.wanxiang.engine.service.player.PlayerCardAssistantService;
import com.wanxiang.engine.service.player.PlayerCardService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 开局自定义主角卡 */
@RestController
@RequestMapping("/api/player-card")
@RequiredArgsConstructor
public class PlayerCardController {

    private final PlayerCardService playerCardService;
    private final PlayerCardAssistantService assistantService;

    @GetMapping
    public Map<String, Object> get() {
        return playerCardService.getCard();
    }

    @PostMapping
    public Map<String, Object> save(@RequestBody Map<String, Object> body) throws Exception {
        return playerCardService.saveCard(body);
    }

    @PostMapping("/assist")
    public Map<String, Object> assist(@RequestBody Map<String, Object> body) {
        return assistantService.assist(body);
    }
}
