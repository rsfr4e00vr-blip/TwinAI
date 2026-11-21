package com.twinai.app.shizuku;

interface ITwinAIPrivilegedService {
    void destroy() = 16777114;
    String getDeviceInfo();
    int getScreenBrightness();
    String setScreenBrightness(int value);
    String setScreenTimeout(int milliseconds);
    String setAnimationScale(float scale);
    String forceStopApp(String packageName);
}