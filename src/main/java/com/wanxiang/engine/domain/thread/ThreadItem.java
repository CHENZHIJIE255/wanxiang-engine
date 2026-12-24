package com.wanxiang.engine.domain.thread;

import lombok.*;

/** 未决线索 / 欠账 / 承诺领域模型。 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ThreadItem {

    private String id;
    private String text;
    private String expires;
    private String status;
}
