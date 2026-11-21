package com.twinai.app.shizuku;

interface ITwinAIPrivilegedService {
    String getDeviceInfo() = 1;
    int getScreenBrightness() = 2;
    String setScreenBrightness(int value) = 3;
    String setScreenTimeout(int milliseconds) = 4;
    String setAnimationScale(float scale) = 5;
    String forceStopApp(String packageName) = 6;
    void destroy() = 16777114;
}
