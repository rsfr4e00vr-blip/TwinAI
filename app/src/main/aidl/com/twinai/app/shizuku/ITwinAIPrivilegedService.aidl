package com.twinai.app.shizuku;

interface ITwinAIPrivilegedService {
    String getDeviceInfo();
    int getScreenBrightness();
    String setScreenBrightness(int value);
    String setScreenTimeout(int milliseconds);
    String setAnimationScale(float scale);
    String forceStopApp(String packageName);
}