package com.wanxiang.engine.editor.protocol;

import java.util.List;

public record ModelTurn(String content, List<ParsedAction> actions, int promptTokens, int completionTokens, String rawForErrors) {}
