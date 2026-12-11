package com.inject;

/** 跨「关闭面板 / 回到游戏 / 再打开」保留搜索状态。 */
final class ToolState {
    static volatile int type = MemTool.T_DWORD;
    static volatile int op = MemTool.OP_EQ;
    static volatile long[] results = new long[0];
    static volatile double[] vals = new double[0];
    static volatile String valueText = "";
    static volatile double lastValue = Double.NaN;

    private ToolState() {
    }
}
