package com.leaf.hyperdragshare.codex;

import android.hardware.HardwareBuffer;
import android.os.Bundle;
import android.os.ResultReceiver;

oneway interface ISystemHyperDrag {
    void configure(in ResultReceiver settings);
    void find(long gesture, in Bundle sample, in ResultReceiver result);
    void prepareImage(long gesture, in HardwareBuffer buffer, in ResultReceiver result);
    void show(long gesture, float x, float y);
    void pointer(long gesture, int action, float x, float y, long time, boolean panel);
}
