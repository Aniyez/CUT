# CUT Android

CUT 是基于 Kotlin、Jetpack Compose 和 Android Media3 的视频编辑与批量压缩应用。

- 归档基线：**0.7.4**，versionCode **85**，应用 ID `app.cut.video.preview`。
- `app/src/main/` 是原生界面、播放、素材管理和导出代码；`app/src/test/` 与 `app/src/androidTest/` 分别是 JVM 和 Android 设备测试。
- 导出视频设置依次为「格式｜编码｜帧率｜分辨率」。下一行是「宽｜锁链｜高」，其下「质量」区切换「码率｜大小」。
- 现有导出使用 Media3、MediaCodec 和对应封装组件；未集成 FFmpeg。

## 构建

1. 安装 JDK 21、Android SDK Platform 37.1 和 Android SDK Build-Tools 37.0.0。
2. 用 Android Studio 打开本目录，或设置 `ANDROID_HOME` 指向本机 Android SDK；也可以在本机新建 `local.properties` 并写入 `sdk.dir=你的 SDK 路径`。
3. macOS / Linux：

   ```sh
   ./gradlew :app:assembleDebug :app:testDebugUnitTest
   ```

   Windows：`gradlew.bat :app:assembleDebug :app:testDebugUnitTest`。

APK 输出到 `app/build/outputs/apk/debug/`。没有真机时只能验证构建和 JVM 单测，不能替代努比亚手机上的播放、手势或导出验收。新机器上的调试签名通常不能覆盖此前分发 APK；需要覆盖升级时，在原有签名环境构建。签名密钥、账号凭据、个人素材、APK、缓存和本机配置不随源码提交。

上游 Compressor Edge 的许可见 `LICENSE` 与应用内 `UPSTREAM-LICENSE.txt`。
