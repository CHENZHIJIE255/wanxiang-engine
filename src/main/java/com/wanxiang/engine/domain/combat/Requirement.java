package com.wanxiang.engine.domain.combat;

import java.util.List;

/** 行动可用性谓词；支持状态、HP 条件与 all/any/not。 */
public sealed interface Requirement
        permits Requirement.HasStatus, Requirement.LacksStatus,
                Requirement.HpAtLeast, Requirement.HpAtMost,
                Requirement.AllOf, Requirement.AnyOf, Requirement.Not {

    record HasStatus(String statusId) implements Requirement {
        public HasStatus {
            statusId = requireStatus(statusId);
        }
    }

    record LacksStatus(String statusId) implements Requirement {
        public LacksStatus {
            statusId = requireStatus(statusId);
        }
    }

    record HpAtLeast(int hp) implements Requirement {
        public HpAtLeast {
            if (hp < 0) throw new IllegalArgumentException("hp cannot be negative");
        }
    }

    record HpAtMost(int hp) implements Requirement {
        public HpAtMost {
            if (hp < 0) throw new IllegalArgumentException("hp cannot be negative");
        }
    }

    record AllOf(List<Requirement> requirements) implements Requirement {
        public AllOf {
            requirements = requirements == null ? List.of() : List.copyOf(requirements);
        }
    }

    record AnyOf(List<Requirement> requirements) implements Requirement {
        public AnyOf {
            requirements = requirements == null ? List.of() : List.copyOf(requirements);
        }
    }

    record Not(Requirement requirement) implements Requirement {
        public Not {
            if (requirement == null) throw new IllegalArgumentException("requirement is required");
        }
    }

    static String requireStatus(String statusId) {
        if (statusId == null || statusId.isBlank()) throw new IllegalArgumentException("statusId is required");
        return statusId.trim();
    }
}
