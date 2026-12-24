package com.wanxiang.engine.domain.actor;

import com.wanxiang.engine.domain.shared.BeliefLayer;
import com.wanxiang.engine.domain.shared.TruthValue;
import lombok.*;

/** 角色“以为”的事实领域模型：可与真相不一致。 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Belief {

    private String id;
    private String holderId;
    private String text;
    private BeliefLayer layer;
    private double certainty;
    private TruthValue truthValue;
    private String source;

    @Builder.Default
    private boolean falsifiable = true;

    private String factId;
}
