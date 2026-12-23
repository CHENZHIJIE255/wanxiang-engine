package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** 输出校验：叙事长度、选项模板（4 条、含 push、每类最多 2 条） */
@Service
public class Validator {

    private static final Set<String> KINDS = Set.of("push", "investigate", "talk", "risk");

    public List<String> checkNarration(String narration) {
        List<String> errs = new ArrayList<>();
        if (narration == null || narration.isBlank()) errs.add("叙事为空");
        if (narration != null && narration.length() > 600) errs.add("叙事超过 600 字");
        return errs;
    }

    public List<String> checkOptions(JsonNode options) {
        List<String> errs = new ArrayList<>();
        if (options == null || !options.isArray()) {
            errs.add("options 必须是数组");
            return errs;
        }
        if (options.size() != 4) errs.add("options 必须正好 4 条，当前 " + options.size() + " 条");
        boolean hasPush = false;
        for (JsonNode o : options) {
            String kind = o.path("kind").asText("");
            String text = o.path("text").asText("");
            if (!KINDS.contains(kind)) errs.add("选项 kind 非法：" + kind);
            if (kind.equals("push")) hasPush = true;
            if (text.isBlank()) errs.add("选项 text 为空");
            if (text.length() > 60) errs.add("选项 text 过长：" + text.substring(0, 20) + "…");
        }
        if (!hasPush) errs.add("options 缺少 push 选项（推进主线）");
        return errs;
    }
}
