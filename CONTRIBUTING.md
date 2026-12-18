# Contributing & Secondary Development · 贡献与二次开发指南

欢迎基于 **创世实验台（Genesis Lab）** 进行学习、Fork、扩展新元素/新世界阶段，或提交 Issue 与 Pull Request。

## 1. 快速开始（任意本机环境）

无需特殊的远端构建机，只要本机具备以下环境即可直接构建和测试：

- **JDK 17**（`JAVA_HOME`）
- **Android SDK Platform 35** 与 **Android SDK Build-Tools 35.x**（`ANDROID_HOME` 或在仓库根目录创建 `local.properties` 写入 `sdk.dir=/path/to/android-sdk`）
- 可访问 `settings.gradle.kts` 中的公开 Maven 仓库（Google、Maven Central、Volcengine PICO Maven）

```bash
# 运行全部 JVM 单元测试（覆盖 40 元素 / 60 配方拓扑校验、神谕、演示与存档）
./gradlew :app:testDebugUnitTest

# 构建 Debug APK（仅 arm64-v8a，目标 PICO OS 6 / API 35）
./gradlew :app:assembleDebug

# 安装到 PICO 模拟器或真机（需已安装 @picoxr/pico-cli）
pico-cli app install app/build/outputs/apk/debug/app-debug.apk --replace --grant-permissions
pico-cli app launch com.genesislab.spatial
```

## 2. 二次开发扩展入口

本项目采用数据驱动与模块化架构，完整的新增**元素 / 配方 / 额外风景 / 世界演化阶段（关卡）/ 房间天象与独立主题改造**步骤请直接查阅 **[EXTENDING.md](EXTENDING.md)**。常见入口速览：

1. **新增元素与配方**：编辑 `app/src/main/assets/data/elements_recipes.json`，详细字段、图论约束与单测清单见 [EXTENDING.md](EXTENDING.md) 与 [README.md — 示例扩展](README.md#示例扩展--add-an-element)。
2. **新增或替换 3D 模型与音效**：
   - 修改 `tools/generate_models.py` 后运行 `python3 tools/generate_models.py` 重新生成 42 个 GLB 与 `manifest.json`；
   - 修改 `tools/generate_audio.py` 后运行 `python3 tools/generate_audio.py` 重新合成 WAV 音效；
   - 如替换自定义 `.glb` / `.wav`，请同步更新 `manifest.json` 并确保资源后缀保留在 `app/build.gradle.kts` 的 `androidResources.noCompress` 中。
3. **新增微缩世界风景或天象特效**：
   - 风景演出：`app/src/main/java/com/genesislab/spatial/spatial/MicroWorld.kt`；
   - 合成与天气特效：`SynthesisEffects.kt`、`LightningStrikeEffect.kt`、`RoomWeatherEffects.kt`；
   - 合成反馈档位：对应元素的 VFX 分档配置与单测。
4. **扩展空间 UI 窗口**：
   - 窗口注册：`app/src/main/java/com/genesislab/spatial/Main.kt`；
   - 三窗页面：`app/src/main/java/com/genesislab/spatial/content/windows/`（图鉴 `CodexWindow.kt`、演化图谱 `GraphWindow.kt`、手记与控制 `LogWindow.kt`）。

## 3. 工程规范与 PR 检查清单

提交 PR 前请确认以下硬性约束：

- **100% SpatialUI**：全部 2D 界面必须使用 `com.pico.spatial.ui.design.*` 与 `PicoTheme`，严禁引入 `androidx.compose.material*`。
- **ECS 与生命周期纪律**：每帧 3D 动画与磁吸更新留在 `GenesisEcsSystem`，不要放入 Compose 重组循环；所有 Entity / Component 变更必须在主线程执行；实体命名使用 `snake_case`（PICO SDK 不允许连字符 `-`）；不要在同一个 `pointerInput` 块中同时注册两个 `detectSpatial*` 手势识别器。
- **不提交敏感或本机文件**：请勿提交 `local.properties`、密钥库（`*.jks` / `*.keystore`）、本机绝对路径或任何 API Key。
- **测试通过**：至少通过 `./gradlew :app:testDebugUnitTest`，且未新增未声明的第三方版权素材。
