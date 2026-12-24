package com.wanxiang.engine.domain.content;

import lombok.*;

/** 角色组织成员关系领域模型，带密级。 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Membership {

    private String id;
    private String actorId;
    private String orgId;
    private String role;
    private int clearance;
    private int sinceDay;
}
