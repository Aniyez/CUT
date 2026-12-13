# CUT Android

CUT 是一款面向手机的 Android 视频编辑与批量压缩工具。目标是在一套流程里完成素材整理、基础剪辑和批量导出，尤其方便处理手机、运动相机和无人机拍摄的素材。

**当前进度：0.7.4 开发预览（versionCode 85）。** 已完成 APK 构建及 161 项 JVM 单测。真机上的手势、播放流畅度和编码兼容性仍待系统验收。仓库提供源码和构建说明，不附安装包。

## 目前可以做什么

- **导入与整理**：从图库或文件批量导入，在缩略图和原数据视图间切换。移出媒体池只移除项目引用，不删除原片。
- **预览与剪辑**：播放、倒放、拖动预览、时间轴双指缩放、逐帧修剪与变速。修剪不修改原片。
- **批量导出**：配置「格式｜编码｜帧率｜分辨率」，支持按原比例联动自定义宽高，并按码率或目标大小设置压缩。可设置音轨与文件命名，导出前通过队列核对参数。
- **技术路线**：Kotlin、Jetpack Compose、Android Media3 和 MediaCodec。编码和封装选项受设备及输出格式约束；当前未集成 FFmpeg。

## 后续方向

1. **先把预览和剪辑跑稳。** 用同一批素材实测高码率 4K、120/240 fps 和竖屏视频，优先排查倒放卡顿、拖动定位和正倒放切换，并回归验证逐帧修剪与导出边界。
2. **补齐导出的真机验证。** 对照系统相册与文件管理器，核验输出尺寸、音画同步、实际文件大小和拍摄时间。用原始素材分别验证 GPS 与陀螺仪数据的读取、保留和导出后回读。
3. **再扩展创作工具与格式。** 探索自定义 LUT、色彩空间转换和 Gyroflow 防抖；按需求评估 MOV、MKV、GIF 等输出。先测兼容性、速度和包体，再决定是否引入 FFmpeg。

## 构建

1. 安装 JDK 21、Android SDK Platform 37.1 和 Android SDK Build-Tools 37.0.0。
2. 用 Android Studio 打开仓库根目录，或将 `ANDROID_HOME` 指向本机 Android SDK。
3. macOS / Linux：

   ```sh
   ./gradlew :app:assembleDebug :app:testDebugUnitTest
   ```

   Windows：`gradlew.bat :app:assembleDebug :app:testDebugUnitTest`。

APK 输出到 `app/build/outputs/apk/debug/`。应用 ID 为 `app.cut.video.preview`。覆盖安装已有 APK 需要使用与旧包相同的签名；本地调试签名不同的构建请先备份，再单独安排测试。

`app/src/main/` 包含应用源码；`app/src/test/` 与 `app/src/androidTest/` 分别包含 JVM 和 Android 设备测试。

## 许可

上游 Compressor Edge 的许可见 [LICENSE](LICENSE) 和 [UPSTREAM-LICENSE.txt](app/src/main/assets/UPSTREAM-LICENSE.txt)。
