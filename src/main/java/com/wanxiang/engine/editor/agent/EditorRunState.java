package com.wanxiang.engine.editor.agent;

/** 单次编辑器 Agent 运行期间需要跨模型轮次与工具循环保持的可变状态。 */
public final class EditorRunState {

    int step;
    int invalidCount;
    int gateBlocks;
    boolean stageGateDone;
    String gateStageId;
    String gateStageTitle = "";
    String lastToolFailureFp = "";
    int sameToolFailureCount;

    int runStartRevision;
    boolean nativeTools;

    public int step() { return step; }
    public int invalidCount() { return invalidCount; }
    public int gateBlocks() { return gateBlocks; }
    public boolean stageGateDone() { return stageGateDone; }
    public String gateStageId() { return gateStageId; }
    public String gateStageTitle() { return gateStageTitle; }
}
