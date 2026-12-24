package com.wanxiang.engine.domain.content;

import com.wanxiang.engine.domain.shared.OwnerType;
import lombok.*;

/** 长文本领域模型：人物散文、例子、支线起因/真相/场景。 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TextBlock {

    private String id;
    private OwnerType ownerType;
    private String ownerId;
    private String field;
    private String content;
    private boolean gmOnly;
}
