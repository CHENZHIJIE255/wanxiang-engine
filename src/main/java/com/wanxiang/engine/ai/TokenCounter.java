package com.wanxiang.engine.ai;

import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.Encoding;
import com.knuddels.jtokkit.api.EncodingType;

/**
 * Token 计数工具（jtokkit，Apache-2.0）。使用 CL100K_BASE 作为 OpenAI/DeepSeek 等模型的通用估算基准，
 * 用于提示词预算与上下文裁剪；实际计费以模型端点返回的 usage 为准。
 */
public final class TokenCounter {

    private TokenCounter() {}

    private static final class Holder {
        static final Encoding ENCODING = Encodings.newLazyEncodingRegistry().getEncoding(EncodingType.CL100K_BASE);
    }

    public static int count(String text) {
        if (text == null || text.isEmpty()) return 0;
        return Holder.ENCODING.countTokens(text);
    }
}
