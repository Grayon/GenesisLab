# Third-Party Notices · 第三方依赖与资产声明

`Genesis Lab（创世实验台）` 的原创源代码、配方数据与程序化资产生成脚本依据仓库根目录的 [MIT License](LICENSE) 开源。以下列出本项目使用的原创程序化资产情况与第三方开源/平台依赖说明，方便其他开发者合规复现与二次开发。

## 1. 原创程序化媒体资产（零外部版权素材）

本仓库中的所有 3D 模型、音效与空间图标均由 `tools/` 目录下的 Python 标准库脚本程序化生成，**不包含任何第三方下载的商业或外部版权模型、音频采样或图标素材**：

| 资产目录 | 生成脚本 | 数量与格式 | 授权 |
| :--- | :--- | :--- | :--- |
| `app/src/main/assets/models/` | `tools/generate_models.py` | 42 个 `.glb` + `manifest.json` | MIT（原创生成） |
| `tools/realistic_models/` | `tools/generate_models_realistic.py` | 42 个 `.glb` + `manifest.json` | MIT（原创生成） |
| `app/src/main/assets/audio/` | `tools/generate_audio.py` | 9 个 44.1 kHz PCM16 `.wav` | MIT（原创合成） |
| `app/src/main/res/mipmap-*/`、`docs/submission/icon_1024x1024.png` | `tools/generate_icon.py` | 分层空间图标与启动图 `.png` | MIT（原创绘制） |
| `docs/submission/` 封面、海报与截图 | `tools/generate_submission_assets.py` + 模拟器实录 | `.png` | MIT（原创截帧与排版） |

## 2. 第三方构建与运行时依赖

以下依赖在构建时由 Gradle 从 `settings.gradle.kts` 配置的公开仓库（Google Maven、Maven Central、Gradle Plugin Portal、Volcengine PICO Maven）拉取，未将二进制 SDK 打包提交至本仓库，各自受其上游许可协议约束：

| 组件 / 依赖 | 版本 | 用途 | 许可协议 / 归属 |
| :--- | :--- | :--- | :--- |
| **PICO Spatial SDK BOM** (`com.pico.spatial:bom` 及 `core` / `ui:platform` / `foundation` / `design` / `sense` / `tracking`) | `6.3.4` | PICO OS 6 空间容器、SpatialUI、ECS 与手势追踪 | PICO Developer SDK Terms / Proprietary（字节跳动 PICO） |
| **Kotlin / Compose Compiler Plugin** | `2.1.20` | 编程语言与 Compose 编译器 | Apache License 2.0（JetBrains） |
| **Android Gradle Plugin (AGP)** | `8.13.2` | Android 构建插件 | Apache License 2.0（Google） |
| **Gradle Wrapper** | `8.13` | 构建工具封装 | Apache License 2.0（Gradle Inc.） |
| **AndroidX Core KTX** (`androidx.core:core-ktx`) | `1.13.0` | Android Kotlin 扩展 | Apache License 2.0（Google） |
| **AndroidX AppCompat** (`androidx.appcompat:appcompat`) | `1.6.1` | Android Activity 兼容支持 | Apache License 2.0（Google） |
| **AndroidX Annotation** (`androidx.annotation:annotation`) | `1.7.0` | 线程与空安全注解 | Apache License 2.0（Google） |
| **JUnit 4** (`junit:junit`) | `4.13.2` | JVM 单元测试 | Eclipse Public License 1.0 |
| **AndroidX Test JUnit & Espresso** (`androidx.test.ext:junit`, `espresso-core`) | `1.3.0` / `3.7.0` | Android 仪器化测试 | Apache License 2.0（Google） |

> 本项目严格遵循 PICO OS 6 SpatialUI 规范，**不包含** `androidx.compose.material` / `androidx.compose.material3` 依赖，并已在 `app/build.gradle.kts` 中显式排除冲突的 `androidx.compose.ui` / `foundation` 传递依赖。
